import http from "k6/http";
import { check, sleep } from "k6";
import { Counter, Rate, Trend } from "k6/metrics";

const cacheHits = new Counter("redirect_cache_hits");
const cacheMisses = new Counter("redirect_cache_misses");
const redirectLatency = new Trend("redirect_latency", true);
const redirectFailures = new Rate("redirect_failures");
const baseUrl = __ENV.BASE_URL || "http://localhost:8080";
const code = __ENV.SHORT_CODE;

export const options = {
  stages: [
    { duration: "30s", target: 10 },
    { duration: "2m", target: 10 },
    { duration: "30s", target: 0 },
  ],
  thresholds: {
    http_req_failed: ["rate<0.01"],
    http_req_duration: ["p(95)<500"],
    redirect_failures: ["rate<0.01"],
  },
};

export function setup() {
  if (!code) {
    throw new Error("Set SHORT_CODE to an existing short-link code before running this test.");
  }
  const warmup = http.get(`${baseUrl}/${encodeURIComponent(code)}`, { redirects: 0 });
  check(warmup, { "warm-up redirect returns 302": (response) => response.status === 302 });
}

export default function () {
  const response = http.get(`${baseUrl}/${encodeURIComponent(code)}`, { redirects: 0 });
  const validRedirect = check(response, {
    "redirect returns 302": (result) => result.status === 302,
    "redirect has a Location header": (result) => Boolean(result.headers.Location),
  });
  redirectFailures.add(!validRedirect);
  redirectLatency.add(response.timings.duration, { cache: response.headers["X-Redirect-Cache"] || "unknown" });
  if (response.headers["X-Redirect-Cache"] === "HIT") cacheHits.add(1);
  if (response.headers["X-Redirect-Cache"] === "MISS") cacheMisses.add(1);
  sleep(0.1);
}
