import { FormEvent, useEffect, useMemo, useRef, useState } from "react";
import QRCode from "qrcode";

type ShortLink = {
  code: string;
  shortUrl: string;
  originalUrl: string;
  createdAt: string;
  expiresAt: string | null;
  pending?: boolean;
};

type LinkPage = {
  content: ShortLink[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
};

type ClickAnalytics = {
  enabled: boolean;
  totalClicks: number;
  dailyClicks: { date: string; clicks: number }[];
};

type AliasState = "idle" | "checking" | "available" | "taken" | "invalid";
type Filter = "all" | "active" | "expired";
type Page = "landing" | "workspace";

const API_URL = import.meta.env.VITE_API_URL ?? "http://localhost:8080";

function isExpired(link: ShortLink) {
  return link.expiresAt !== null && new Date(link.expiresAt).getTime() <= Date.now();
}

function formatCreatedAt(value: string) {
  const date = new Date(value);
  const minutes = Math.max(0, Math.floor((Date.now() - date.getTime()) / 60_000));
  if (minutes < 1) return "Just now";
  if (minutes < 60) return `${minutes}m ago`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return `${hours}h ago`;
  return date.toLocaleDateString(undefined, { month: "short", day: "numeric" });
}

function expirationLabel(value: string | null) {
  if (!value) return "Never expires";
  const days = Math.ceil((new Date(value).getTime() - Date.now()) / 86_400_000);
  if (days <= 0) return "Expired";
  if (days === 1) return "Expires tomorrow";
  return `Expires in ${days}d`;
}

function destinationHost(url: string) {
  try {
    return new URL(url).hostname;
  } catch {
    return "";
  }
}

export default function App() {
  const [page, setPage] = useState<Page>("landing");
  const [links, setLinks] = useState<ShortLink[]>([]);
  const [currentPage, setCurrentPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [totalElements, setTotalElements] = useState(0);
  const [url, setUrl] = useState("");
  const [alias, setAlias] = useState("");
  const [expiresAt, setExpiresAt] = useState("");
  const [utmOpen, setUtmOpen] = useState(false);
  const [utmSource, setUtmSource] = useState("");
  const [utmMedium, setUtmMedium] = useState("");
  const [utmCampaign, setUtmCampaign] = useState("");
  const [aliasState, setAliasState] = useState<AliasState>("idle");
  const [search, setSearch] = useState("");
  const [filter, setFilter] = useState<Filter>("all");
  const [expandedCode, setExpandedCode] = useState<string | null>(null);
  const [clickAnalytics, setClickAnalytics] = useState<ClickAnalytics | null>(null);
  const [analyticsLoading, setAnalyticsLoading] = useState(false);
  const [analyticsError, setAnalyticsError] = useState("");
  const [qrLink, setQrLink] = useState<ShortLink | null>(null);
  const [qrDataUrl, setQrDataUrl] = useState("");
  const [error, setError] = useState("");
  const [isLoading, setIsLoading] = useState(true);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [copiedCode, setCopiedCode] = useState<string | null>(null);
  const searchRef = useRef<HTMLInputElement>(null);
  const urlRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    const controller = new AbortController();
    setIsLoading(true);
    fetch(`${API_URL}/api/links?page=${currentPage}&size=50`, { signal: controller.signal })
      .then(async (response) => {
        if (!response.ok) throw new Error("Could not load your links.");
        const result = (await response.json()) as LinkPage;
        setLinks(result.content);
        setTotalPages(result.totalPages);
        setTotalElements(result.totalElements);
      })
      .catch((loadError: unknown) => {
        if (loadError instanceof Error && loadError.name !== "AbortError") {
          setError(`${loadError.message} Make sure the API and PostgreSQL are running.`);
        }
      })
      .finally(() => {
        if (!controller.signal.aborted) setIsLoading(false);
      });
    return () => controller.abort();
  }, [currentPage]);

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === "k") {
        event.preventDefault();
        searchRef.current?.focus();
      }
      if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === "n") {
        event.preventDefault();
        urlRef.current?.focus();
      }
      if (event.key === "Escape") {
        setQrLink(null);
        setExpandedCode(null);
      }
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, []);

  useEffect(() => {
    if (!expandedCode) {
      setClickAnalytics(null);
      return;
    }

    const controller = new AbortController();
    setAnalyticsLoading(true);
    setAnalyticsError("");
    setClickAnalytics(null);
    fetch(`${API_URL}/api/links/${encodeURIComponent(expandedCode)}/analytics`, { signal: controller.signal })
      .then(async (response) => {
        if (!response.ok) throw new Error("Could not load click analytics.");
        setClickAnalytics((await response.json()) as ClickAnalytics);
      })
      .catch((analyticsError: unknown) => {
        if (analyticsError instanceof Error && analyticsError.name !== "AbortError") {
          setAnalyticsError(analyticsError.message);
        }
      })
      .finally(() => {
        if (!controller.signal.aborted) setAnalyticsLoading(false);
      });

    return () => controller.abort();
  }, [expandedCode]);

  useEffect(() => {
    const normalized = alias.trim();
    if (!normalized) {
      setAliasState("idle");
      return;
    }
    if (!/^[a-zA-Z0-9_-]{3,32}$/.test(normalized)) {
      setAliasState("invalid");
      return;
    }

    const controller = new AbortController();
    setAliasState("checking");
    const timeout = window.setTimeout(async () => {
      try {
        const response = await fetch(
          `${API_URL}/api/links/availability?alias=${encodeURIComponent(normalized)}`,
          { signal: controller.signal },
        );
        setAliasState(response.status === 204 ? "available" : response.status === 409 ? "taken" : "invalid");
      } catch (checkError) {
        if (checkError instanceof Error && checkError.name !== "AbortError") {
          setAliasState("invalid");
        }
      }
    }, 300);
    return () => {
      window.clearTimeout(timeout);
      controller.abort();
    };
  }, [alias]);

  useEffect(() => {
    let active = true;
    setQrDataUrl("");
    if (qrLink) {
      QRCode.toDataURL(qrLink.shortUrl, { width: 240, margin: 2, color: { dark: "#0f172a", light: "#ffffff" } })
        .then((dataUrl) => {
          if (active) setQrDataUrl(dataUrl);
        })
        .catch(() => {
          if (active) setError("Could not generate the QR code.");
        });
    }
    return () => { active = false; };
  }, [qrLink]);

  const filteredLinks = useMemo(() => {
    const term = search.trim().toLowerCase();
    return links.filter((link) => {
      const expired = isExpired(link);
      const matchesFilter = filter === "all" || (filter === "expired" ? expired : !expired);
      const matchesSearch = !term
        || link.code.toLowerCase().includes(term)
        || link.originalUrl.toLowerCase().includes(term);
      return matchesFilter && matchesSearch;
    });
  }, [filter, links, search]);

  const host = destinationHost(url.trim());
  const aliasCanSubmit = aliasState === "idle" || aliasState === "available";

  function navigateToSection(section: string) {
    setPage("landing");
    window.setTimeout(() => {
      document.getElementById(section)?.scrollIntoView({ behavior: "smooth" });
    }, 0);
  }

  function openWorkspace() {
    setPage("workspace");
    window.scrollTo({ top: 0, behavior: "smooth" });
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError("");
    if (!aliasCanSubmit) {
      setError(aliasState === "taken" ? "That custom slug is already taken." : "Wait for a valid custom slug.");
      return;
    }

    let destination: URL;
    try {
      destination = new URL(url.trim());
      if (!["http:", "https:"].includes(destination.protocol)) throw new Error();
    } catch {
      setError("Enter a valid HTTP or HTTPS URL.");
      return;
    }
    if (utmSource) destination.searchParams.set("utm_source", utmSource);
    if (utmMedium) destination.searchParams.set("utm_medium", utmMedium);
    if (utmCampaign) destination.searchParams.set("utm_campaign", utmCampaign);

    setIsSubmitting(true);
    setCurrentPage(0);
    const optimisticCode = `pending-${Date.now()}`;
    const optimisticLink: ShortLink = {
      code: optimisticCode,
      shortUrl: "Creating your link…",
      originalUrl: destination.toString(),
      createdAt: new Date().toISOString(),
      expiresAt: expiresAt ? new Date(expiresAt).toISOString() : null,
      pending: true,
    };
    setLinks((current) => [optimisticLink, ...current]);

    try {
      const response = await fetch(`${API_URL}/api/links`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          url: destination.toString(),
          alias: alias.trim() || null,
          expiresAt: expiresAt ? new Date(expiresAt).toISOString() : null,
        }),
      });
      const body = (await response.json()) as ShortLink | { message?: string };
      if (!response.ok) {
        throw new Error("message" in body && body.message ? body.message : "Could not create this link.");
      }
      const created = body as ShortLink;
      setLinks((current) => current.map((link) => link.code === optimisticCode ? created : link));
      setTotalElements((current) => current + 1);
      setTotalPages(Math.ceil((totalElements + 1) / 50));
      setUrl("");
      setAlias("");
      setExpiresAt("");
      setUtmSource("");
      setUtmMedium("");
      setUtmCampaign("");
      setUtmOpen(false);
    } catch (submitError) {
      setLinks((current) => current.filter((link) => link.code !== optimisticCode));
      setError(submitError instanceof Error ? submitError.message : "Could not create this link.");
    } finally {
      setIsSubmitting(false);
    }
  }

  async function copyLink(link: ShortLink) {
    if (link.pending) return;
    try {
      await navigator.clipboard.writeText(link.shortUrl);
      setCopiedCode(link.code);
      window.setTimeout(() => setCopiedCode((current) => current === link.code ? null : current), 1600);
    } catch {
      setError("Copy failed. Select and copy the short URL instead.");
    }
  }

  async function deleteLink(link: ShortLink) {
    if (!window.confirm(`Delete ${link.shortUrl}? This cannot be undone.`)) return;
    setLinks((current) => current.filter((item) => item.code !== link.code));
    setTotalElements((current) => Math.max(0, current - 1));
    setTotalPages(Math.ceil(Math.max(0, totalElements - 1) / 50));
    try {
      const response = await fetch(`${API_URL}/api/links/${encodeURIComponent(link.code)}`, { method: "DELETE" });
      if (!response.ok) throw new Error("Could not delete this link.");
      setExpandedCode(null);
    } catch (deleteError) {
      setLinks((current) => [...current, link].sort((a, b) => Date.parse(b.createdAt) - Date.parse(a.createdAt)));
      setTotalElements((current) => current + 1);
      if (links.length === 1 && currentPage > 0) {
        setCurrentPage((current) => Math.max(0, current - 1));
      }
      setError(deleteError instanceof Error ? deleteError.message : "Could not delete this link.");
    }
  }

  return (
    <div className="app-shell">
      {page === "landing" ? (
        <LandingHeader onOpenWorkspace={openWorkspace} />
      ) : (
        <header className="top-nav workspace-nav">
          <button className="brand brand-button" onClick={() => setPage("landing")} aria-label="Back to LinkPulse home">
            <span className="brand-icon" aria-hidden="true"><LinkIcon /></span>
            <span>LinkPulse</span>
            <span className="workspace-label">WORKSPACE</span>
          </button>
          <div className="nav-actions">
            <label className="search-box">
              <SearchIcon />
              <input
                ref={searchRef}
                aria-label="Search links"
                placeholder="Search links..."
                value={search}
                onChange={(event) => setSearch(event.target.value)}
              />
              <kbd>⌘ K</kbd>
            </label>
            <button className="primary-button nav-create" onClick={() => urlRef.current?.focus()}>
              <span aria-hidden="true">+</span> New link
            </button>
          </div>
        </header>
      )}

      {page === "landing" ? (
        <LandingPage onOpenWorkspace={openWorkspace} />
      ) : (
      <main className="workspace" id="workspace">
        <section className="creator-panel" aria-labelledby="create-heading">
          <div className="section-heading">
            <div>
              <p className="eyebrow">LINK WORKSPACE</p>
              <h1 id="create-heading">Create a new link</h1>
              <p className="subheading">Shorten, customize, and share in one place.</p>
            </div>
            <span className="secure-label"><LockIcon /> Links are yours to manage</span>
          </div>

          <form onSubmit={handleSubmit}>
            <label className="field-label" htmlFor="long-url">Destination URL</label>
            <div className="url-entry">
              <LinkIcon />
              <input
                ref={urlRef}
                id="long-url"
                type="url"
                placeholder="Paste a long URL (https://...)"
                value={url}
                onChange={(event) => setUrl(event.target.value)}
                maxLength={2048}
                required
              />
              <button className="primary-button shorten-button" type="submit" disabled={isSubmitting || !aliasCanSubmit}>
                {isSubmitting ? "Shortening…" : "Shorten"}
                {!isSubmitting && <ArrowIcon />}
              </button>
            </div>

            {host && (
              <div className="destination-preview">
                <span className="favicon-tile">{host.slice(0, 1).toUpperCase()}</span>
                <span className="preview-host">{host}</span>
                <span className="preview-path">{new URL(url.trim()).pathname || "/"}</span>
                <span className="preview-note">Destination preview</span>
              </div>
            )}

            <div className="creator-options">
              <div className="slug-field">
                <label htmlFor="custom-alias">Custom slug</label>
                <div className={`slug-input alias-${aliasState}`}>
                  <span className="slug-prefix">sho.rt/</span>
                  <input
                    id="custom-alias"
                    placeholder="optional-slug"
                    value={alias}
                    onChange={(event) => setAlias(event.target.value)}
                    maxLength={32}
                    autoComplete="off"
                  />
                  <AliasIndicator state={aliasState} />
                </div>
              </div>
              <button className={`option-button ${utmOpen ? "selected" : ""}`} type="button" onClick={() => setUtmOpen((open) => !open)}>
                <UtmIcon /> UTM tags
              </button>
              <label className={`option-button expiration-option ${expiresAt ? "selected" : ""}`} htmlFor="expires-at">
                <CalendarIcon />
                <span>{expiresAt ? "Expiration set" : "Set expiry"}</span>
                <input
                  id="expires-at"
                  aria-label="Link expiration date"
                  type="datetime-local"
                  min={new Date(Date.now() + 60_000).toISOString().slice(0, 16)}
                  value={expiresAt}
                  onChange={(event) => setExpiresAt(event.target.value)}
                />
              </label>
            </div>

            {aliasState === "invalid" && alias.trim() && <p className="inline-hint error-text">Use 3–32 letters, numbers, hyphens, or underscores.</p>}
            {aliasState === "taken" && <p className="inline-hint error-text">That slug is already taken.</p>}
            {aliasState === "available" && <p className="inline-hint success-text">This slug is available.</p>}

            {utmOpen && (
              <div className="utm-panel">
                <div className="utm-title"><div><strong>Campaign tracking</strong><span>Added to your destination URL when you create the link.</span></div><button type="button" aria-label="Close UTM builder" onClick={() => setUtmOpen(false)}>×</button></div>
                <div className="utm-fields">
                  <label>Source<input placeholder="newsletter" value={utmSource} onChange={(event) => setUtmSource(event.target.value)} /></label>
                  <label>Medium<input placeholder="email" value={utmMedium} onChange={(event) => setUtmMedium(event.target.value)} /></label>
                  <label>Campaign<input placeholder="spring-launch" value={utmCampaign} onChange={(event) => setUtmCampaign(event.target.value)} /></label>
                </div>
              </div>
            )}
          </form>
        </section>

        <section className="feed-section" aria-labelledby="links-heading">
          <div className="feed-heading">
            <div>
              <h2 id="links-heading">Your links <span className="count-badge">{totalElements}</span></h2>
              <p>Manage and share your shortened URLs. Search and filters apply to this page.</p>
            </div>
            <div className="feed-controls">
              <label className="filter-control"><FilterIcon /><select aria-label="Filter links" value={filter} onChange={(event) => setFilter(event.target.value as Filter)}>
                <option value="all">All links</option>
                <option value="active">Active</option>
                <option value="expired">Expired</option>
              </select><ChevronIcon /></label>
            </div>
          </div>

          {error && <div className="notice error-notice" role="alert"><span>{error}</span><button type="button" aria-label="Dismiss error" onClick={() => setError("")}>×</button></div>}

          {isLoading ? (
            <div className="link-list" aria-label="Loading links">
              {[0, 1, 2].map((item) => <div className="link-skeleton" key={item}><span /><div><i /><i /></div><b /></div>)}
            </div>
          ) : filteredLinks.length === 0 ? (
            <div className="empty-state">
              <span className="empty-icon"><LinkIcon /></span>
              <h3>{search || filter !== "all" ? "No links match your filters" : "Your links will show up here"}</h3>
              <p>{search || filter !== "all" ? "Try a different search or filter." : "Paste a destination URL above to create your first short link."}</p>
              {!search && filter === "all" && <button className="text-button" onClick={() => urlRef.current?.focus()}>Create your first link <ArrowIcon /></button>}
            </div>
          ) : (
            <div className="link-list">
              {filteredLinks.map((link) => (
                <article className={`link-card ${link.pending ? "is-pending" : ""}`} key={link.code}>
                  <div className="link-card-main">
                    <span className="link-favicon">{destinationHost(link.originalUrl).slice(0, 1).toUpperCase() || <LinkIcon />}</span>
                    <div className="link-info">
                      <div className="short-link-line">
                        <a className="short-url" href={link.pending ? undefined : link.shortUrl}>{link.pending ? "Creating your link…" : link.shortUrl}</a>
                        {!link.pending && <button className="icon-action copy-action" title="Copy short link" onClick={() => void copyLink(link)}>{copiedCode === link.code ? <CheckIcon /> : <CopyIcon />}<span>{copiedCode === link.code ? "Copied" : "Copy"}</span></button>}
                        {!link.pending && <button className="icon-action qr-action" title="Show QR code" onClick={() => setQrLink(link)}><QrIcon /><span>QR</span></button>}
                      </div>
                      <a className="destination-url" href={link.originalUrl} target="_blank" rel="noreferrer">{link.originalUrl}</a>
                      <div className="link-meta">
                        <span>Created {formatCreatedAt(link.createdAt)}</span><i />
                        <span className={isExpired(link) ? "expired-text" : ""}>{expirationLabel(link.expiresAt)}</span>
                        {link.pending && <span className="creating-badge">Saving</span>}
                      </div>
                    </div>
                    <div className="card-actions">
                      <button className={`analytics-toggle ${expandedCode === link.code ? "active" : ""}`} onClick={() => setExpandedCode((current) => current === link.code ? null : link.code)}>
                        Analytics <ChevronIcon />
                      </button>
                      <button className="more-button" aria-label="Delete link" title="Delete link" onClick={() => void deleteLink(link)}>•••</button>
                    </div>
                  </div>
                  {expandedCode === link.code && (
                    <div className="analytics-drawer">
                      <div className="analytics-empty-icon"><ChartIcon /></div>
                      {analyticsError ? (
                        <div><strong>Analytics unavailable</strong><p>{analyticsError}</p></div>
                      ) : analyticsLoading || !clickAnalytics ? (
                        <div><strong>Loading click analytics…</strong><p>Click events are processed asynchronously.</p></div>
                      ) : !clickAnalytics.enabled ? (
                        <div><strong>Click analytics are disabled</strong><p>Enable Kafka click-event processing in this environment to collect statistics.</p></div>
                      ) : (
                        <div>
                          <strong>{clickAnalytics.totalClicks.toLocaleString()} total clicks</strong>
                          <p>
                            {clickAnalytics.dailyClicks.length
                              ? clickAnalytics.dailyClicks.slice(0, 7).map((day) => `${day.date}: ${day.clicks}`).join(" · ")
                              : "No recorded clicks yet."}
                          </p>
                        </div>
                      )}
                    </div>
                  )}
                </article>
              ))}
            </div>
          )}
          <div className="feed-footer">
            <span>Showing {links.length ? currentPage * 50 + 1 : 0}–{currentPage * 50 + links.length} of {totalElements}</span>
            <div className="feed-pagination">
              <button className="text-button" disabled={currentPage === 0 || isLoading} onClick={() => setCurrentPage((value) => Math.max(0, value - 1))}>Previous</button>
              <span>{totalPages === 0 ? 0 : currentPage + 1} / {totalPages}</span>
              <button className="text-button" disabled={currentPage + 1 >= totalPages || isLoading} onClick={() => setCurrentPage((value) => value + 1)}>Next</button>
            </div>
          </div>
        </section>
      </main>
      )}
      <SiteFooter
        onOpenWorkspace={openWorkspace}
        onOpenHome={() => {
          setPage("landing");
          window.scrollTo({ top: 0, behavior: "smooth" });
        }}
        onNavigateToSection={navigateToSection}
        isWorkspace={page === "workspace"}
      />

      {qrLink && (
        <div className="modal-backdrop" role="presentation" onMouseDown={(event) => { if (event.target === event.currentTarget) setQrLink(null); }}>
          <section className="qr-modal" role="dialog" aria-modal="true" aria-labelledby="qr-title">
            <button className="modal-close" aria-label="Close QR code" onClick={() => setQrLink(null)}>×</button>
            <div className="modal-eyebrow">SHARE ANYWHERE</div>
            <h2 id="qr-title">Your link, in a QR code</h2>
            <p>Scan to open <strong>{qrLink.shortUrl}</strong></p>
            {qrDataUrl ? <img className="qr-image" src={qrDataUrl} alt={`QR code for ${qrLink.shortUrl}`} /> : <div className="qr-placeholder">Generating…</div>}
            {qrDataUrl && <a className="primary-button download-qr" href={qrDataUrl} download={`${qrLink.code}-qr.png`}>Download PNG <DownloadIcon /></a>}
          </section>
        </div>
      )}
    </div>
  );
}

function LandingHeader({ onOpenWorkspace }: { onOpenWorkspace: () => void }) {
  return (
    <header className="landing-header">
      <div className="landing-header-inner">
        <a className="brand" href="#" aria-label="LinkPulse home">
          <span className="brand-icon" aria-hidden="true"><LinkIcon /></span>
          <span>LinkPulse</span>
        </a>
        <nav className="landing-nav" aria-label="Main navigation">
          <a href="#features">Features</a>
          <a href="#how-it-works">How it works</a>
        </nav>
        <div className="landing-header-actions">
          <button className="header-text-button" onClick={onOpenWorkspace}>Workspace</button>
          <button className="primary-button landing-header-cta" onClick={onOpenWorkspace}>Get started <ArrowIcon /></button>
        </div>
      </div>
    </header>
  );
}

function LandingPage({ onOpenWorkspace }: { onOpenWorkspace: () => void }) {
  return (
    <main className="landing-page">
      <section className="landing-hero">
        <div className="hero-copy">
          <div className="hero-kicker"><span className="kicker-spark">✳</span> A better home for your links</div>
          <h1>Make every link<br />feel <span>right.</span></h1>
          <p className="hero-description">
            Turn long URLs into clean, memorable links. Customize the slug, add campaign tags, and share with confidence.
          </p>
          <div className="hero-actions">
            <button className="primary-button hero-primary" onClick={onOpenWorkspace}>Shorten a link <ArrowIcon /></button>
            <a className="secondary-button" href="#how-it-works">See how it works <span aria-hidden="true">↓</span></a>
          </div>
          <div className="hero-reassurance"><CheckIcon /> Free to get started <span /> No setup required</div>
        </div>

        <div className="hero-visual" aria-label="Example of a shortened link">
          <div className="visual-orbit orbit-one" />
          <div className="visual-orbit orbit-two" />
          <div className="visual-card">
            <div className="visual-card-top">
              <span className="visual-card-label"><span className="live-dot" /> LINK PREVIEW</span>
              <span className="sample-label">SAMPLE</span>
            </div>
            <div className="visual-destination-label">YOUR DESTINATION</div>
            <div className="visual-destination"><span className="destination-favicon">S</span><span>shop.example.com/collections/summer</span></div>
            <div className="visual-connector"><span /><i /><span /></div>
            <div className="visual-result-label">YOUR SHORT LINK</div>
            <div className="visual-result">
              <span className="visual-brand-mark"><LinkIcon /></span>
              <span className="visual-short-url">sho.rt/summer-edit</span>
              <span className="visual-copy-mark"><CopyIcon /></span>
            </div>
            <div className="visual-card-foot"><span><CheckIcon /> Ready to share</span><span>Custom slug</span></div>
          </div>
          <div className="floating-note note-top"><span className="note-icon note-blue"><QrIcon /></span><span><strong>One link, anywhere</strong><small>Social · Email · Print</small></span></div>
          <div className="floating-note note-bottom"><span className="note-icon note-green"><CheckIcon /></span><span><strong>Your link, your rules</strong><small>Set an optional expiry</small></span></div>
          <div className="hero-visual-caption">A little more polished. A lot easier to share.</div>
        </div>
      </section>

      <section className="trust-strip" aria-label="LinkPulse benefits">
        <div><span className="trust-icon"><LinkIcon /></span><span><strong>Easy to remember</strong><small>Clean, customizable short links</small></span></div>
        <div><span className="trust-icon trust-icon-blue"><UtmIcon /></span><span><strong>Ready to measure</strong><small>Add campaign tags as you create</small></span></div>
        <div><span className="trust-icon trust-icon-gold"><QrIcon /></span><span><strong>Simple to share</strong><small>Download a QR code in a click</small></span></div>
      </section>

      <section className="features-section" id="features">
        <div className="section-intro">
          <span className="section-kicker">LESS LINK, MORE YOU</span>
          <h2>Everything you need.<br /><span>Nothing in the way.</span></h2>
          <p>Thoughtful tools for the little details that make a link yours.</p>
        </div>
        <div className="feature-grid">
          <article className="feature-card">
            <span className="feature-icon feature-icon-navy"><LinkIcon /></span>
            <h3>Make it memorable</h3>
            <p>Choose a custom slug that looks good in a message, on a slide, or anywhere you share it.</p>
            <span className="feature-example">sho.rt/<strong>your-thing</strong></span>
          </article>
          <article className="feature-card">
            <span className="feature-icon feature-icon-blue"><UtmIcon /></span>
            <h3>Keep campaigns organized</h3>
            <p>Add UTM source, medium, and campaign values without leaving the link creator.</p>
            <span className="feature-example"><span className="tag-dot" /> utm_campaign=<strong>launch</strong></span>
          </article>
          <article className="feature-card">
            <span className="feature-icon feature-icon-green"><QrIcon /></span>
            <h3>Share it your way</h3>
            <p>Copy your short link or download its QR code. Set an expiration when a link is temporary.</p>
            <span className="feature-example feature-example-ready"><CheckIcon /> Ready when you are</span>
          </article>
        </div>
      </section>

      <section className="steps-section" id="how-it-works">
        <div className="steps-heading">
          <span className="section-kicker">THREE SMALL STEPS</span>
          <h2>Long URL to link-ready.</h2>
          <p>Spend less time tidying links and more time sharing them.</p>
        </div>
        <div className="steps-grid">
          <article className="step-card"><span className="step-number">01</span><h3>Paste your URL</h3><p>Start with any valid web address you want to share.</p></article>
          <span className="step-connector" aria-hidden="true" />
          <article className="step-card"><span className="step-number">02</span><h3>Make it yours</h3><p>Add a custom slug, campaign tags, or an optional expiry date.</p></article>
          <span className="step-connector" aria-hidden="true" />
          <article className="step-card"><span className="step-number">03</span><h3>Share it anywhere</h3><p>Copy your new link or grab a QR code, then you’re all set.</p></article>
        </div>
      </section>

      <section className="landing-cta" id="get-started">
        <div className="cta-pattern" aria-hidden="true"><span /><span /><span /></div>
        <div className="cta-copy"><span>YOUR NEXT LINK STARTS HERE</span><h2>Ready to make it shorter?</h2><p>Your next great link is only a paste away.</p></div>
        <button className="cta-button" onClick={onOpenWorkspace}>Create your first link <ArrowIcon /></button>
      </section>
    </main>
  );
}

function SiteFooter({
  onOpenWorkspace,
  onOpenHome,
  onNavigateToSection,
  isWorkspace,
}: {
  onOpenWorkspace: () => void;
  onOpenHome: () => void;
  onNavigateToSection: (section: string) => void;
  isWorkspace: boolean;
}) {
  return (
    <footer className="site-footer">
      <div className="footer-main">
        <div className="footer-brand-column">
          <button className="brand brand-button footer-brand" onClick={onOpenHome} aria-label="LinkPulse home">
            <span className="brand-icon" aria-hidden="true"><LinkIcon /></span>
            <span>LinkPulse</span>
          </button>
          <p>Short links with a little more intention.</p>
        </div>
        <div className="footer-link-column">
          <h2>Explore</h2>
          <button onClick={() => onNavigateToSection("features")}>Features</button>
          <button onClick={() => onNavigateToSection("how-it-works")}>How it works</button>
        </div>
        <div className="footer-link-column">
          <h2>Your links</h2>
          <button onClick={onOpenWorkspace}>Open workspace</button>
          <button onClick={() => onNavigateToSection("get-started")}>Get started</button>
        </div>
        <div className="footer-note">
          <span className="footer-note-mark"><LockIcon /></span>
          <span><strong>Simple by design</strong><small>Your links stay in your workspace, ready when you need them.</small></span>
        </div>
      </div>
      <div className="footer-bottom">
        <span>© {new Date().getFullYear()} LinkPulse</span>
        <span>{isWorkspace ? "Your links, all in one place." : "Make every link feel right."}</span>
      </div>
    </footer>
  );
}

function AliasIndicator({ state }: { state: AliasState }) {
  if (state === "checking") return <span className="alias-indicator checking" aria-label="Checking availability" />;
  if (state === "available") return <span className="alias-indicator available" aria-label="Available"><CheckIcon /></span>;
  if (state === "taken" || state === "invalid") return <span className="alias-indicator taken" aria-label={state === "taken" ? "Taken" : "Invalid"}>!</span>;
  return null;
}

function LinkIcon() {
  return <svg viewBox="0 0 24 24" fill="none" aria-hidden="true"><path d="M10 13.5a4.5 4.5 0 0 0 6.36 0l3-3A4.5 4.5 0 0 0 13 4.14l-1.72 1.72" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" /><path d="M14 10.5a4.5 4.5 0 0 0-6.36 0l-3 3A4.5 4.5 0 0 0 11 19.86l1.72-1.72" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" /></svg>;
}
function SearchIcon() {
  return <svg viewBox="0 0 20 20" fill="none" aria-hidden="true"><circle cx="8.8" cy="8.8" r="5.8" stroke="currentColor" strokeWidth="1.5" /><path d="m13.2 13.2 4 4" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" /></svg>;
}
function LockIcon() {
  return <svg viewBox="0 0 16 16" fill="none" aria-hidden="true"><rect x="3" y="7" width="10" height="7" rx="1.5" stroke="currentColor" strokeWidth="1.3" /><path d="M5 7V5a3 3 0 0 1 6 0v2" stroke="currentColor" strokeWidth="1.3" /></svg>;
}
function ArrowIcon() {
  return <svg viewBox="0 0 18 18" fill="none" aria-hidden="true"><path d="M3.5 9h11m0 0L9.8 4.3M14.5 9l-4.7 4.7" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" /></svg>;
}
function CheckIcon() {
  return <svg viewBox="0 0 18 18" fill="none" aria-hidden="true"><path d="m3.5 9.2 3.4 3.3 7.6-7.3" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" /></svg>;
}
function CopyIcon() {
  return <svg viewBox="0 0 18 18" fill="none" aria-hidden="true"><rect x="6" y="5" width="9" height="10" rx="1.5" stroke="currentColor" strokeWidth="1.4" /><path d="M12 5V3.8A1.8 1.8 0 0 0 10.2 2H4.8A1.8 1.8 0 0 0 3 3.8v6.4A1.8 1.8 0 0 0 4.8 12H6" stroke="currentColor" strokeWidth="1.4" /></svg>;
}
function QrIcon() {
  return <svg viewBox="0 0 18 18" fill="none" aria-hidden="true"><path d="M2.5 7V3.5h4V7h-4Zm9 0V3.5h4V7h-4Zm-9 7.5V11h4v3.5h-4Zm5.5-9h1.5m-1.5 3h1.5m-1.5 3h1.5m2-3h1m1.5 3h1.5v3H12v-1.5m3-4.5v1.5" stroke="currentColor" strokeWidth="1.2" strokeLinejoin="round" /></svg>;
}
function FilterIcon() {
  return <svg viewBox="0 0 18 18" fill="none" aria-hidden="true"><path d="M3 4.5h12M5.5 9h7M7.5 13.5h3" stroke="currentColor" strokeWidth="1.4" strokeLinecap="round" /></svg>;
}
function ChevronIcon() {
  return <svg viewBox="0 0 16 16" fill="none" aria-hidden="true"><path d="m4 6 4 4 4-4" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" /></svg>;
}
function UtmIcon() {
  return <svg viewBox="0 0 18 18" fill="none" aria-hidden="true"><path d="M3 5.5h12M5.5 9h7M7.5 12.5h3" stroke="currentColor" strokeWidth="1.4" strokeLinecap="round" /></svg>;
}
function CalendarIcon() {
  return <svg viewBox="0 0 18 18" fill="none" aria-hidden="true"><rect x="2.5" y="4" width="13" height="11" rx="2" stroke="currentColor" strokeWidth="1.4" /><path d="M5.5 2.5v3M12.5 2.5v3M2.5 7h13" stroke="currentColor" strokeWidth="1.4" strokeLinecap="round" /></svg>;
}
function ChartIcon() {
  return <svg viewBox="0 0 24 24" fill="none" aria-hidden="true"><path d="M4 19V5m0 14h16M8 15l3-4 3 2 5-6" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" /><path d="M16 7h3v3" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" /></svg>;
}
function DownloadIcon() {
  return <svg viewBox="0 0 18 18" fill="none" aria-hidden="true"><path d="M9 2.5v9m0 0 3.5-3.5M9 11.5 5.5 8M3 13v2h12v-2" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" /></svg>;
}
