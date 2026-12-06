import os
from urllib.parse import parse_qs, quote, unquote, urlencode, urlsplit


database_url = os.environ.get("DATABASE_URL")
if database_url:
    parsed = urlsplit(database_url)
    if parsed.scheme not in {"postgres", "postgresql"} or not parsed.hostname:
        raise ValueError("DATABASE_URL must be a PostgreSQL connection URL")

    database = unquote(parsed.path.lstrip("/"))
    if not database:
        raise ValueError("DATABASE_URL must include a database name")

    query = parse_qs(parsed.query)
    query.setdefault("sslmode", ["require"])
    jdbc_url = (
        f"jdbc:postgresql://{parsed.hostname}:{parsed.port or 5432}/"
        f"{quote(database, safe='')}?{urlencode(query, doseq=True)}"
    )
    os.environ["SPRING_DATASOURCE_URL"] = jdbc_url
    if parsed.username is not None:
        os.environ["SPRING_DATASOURCE_USERNAME"] = unquote(parsed.username)
    if parsed.password is not None:
        os.environ["SPRING_DATASOURCE_PASSWORD"] = unquote(parsed.password)

if not os.environ.get("APP_BASE_URL") and os.environ.get("RENDER_EXTERNAL_URL"):
    os.environ["APP_BASE_URL"] = os.environ["RENDER_EXTERNAL_URL"].rstrip("/")

port = os.environ.get("PORT", "8080")
os.execvp("java", ["java", f"-Dserver.port={port}", "-jar", "/app/app.jar"])
