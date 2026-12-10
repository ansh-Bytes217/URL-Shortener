import http from "k6/http";
import { check, sleep } from "k6";
import { Counter, Rate } from "k6/metrics";

const createdLinks = new Counter("links_created");
const createFailures = new Rate("link_create_failures");
const baseUrl = __ENV.BASE_URL || "http://localhost:8080";
const destination = __ENV.DESTINATION_URL || "https://example.com/k6-performance-test";

export const options = {
  stages: [
    { duration: "30s", target: 5 },
    { duration: "1m", target: 5 },
    { duration: "30s", target: 0 },
  ],
  thresholds: {
    link_create_failures: ["rate<0.01"],
    http_req_duration: ["p(95)<750"],
  },
};

export default function () {
  const response = http.post(
    `${baseUrl}/api/links`,
    JSON.stringify({ url: destination }),
    { headers: { "Content-Type": "application/json" } },
  );
  const created = check(response, {
    "link created": (result) => result.status === 201,
  });
  createFailures.add(!created);
  if (created) createdLinks.add(1);
  sleep(0.2);
}
