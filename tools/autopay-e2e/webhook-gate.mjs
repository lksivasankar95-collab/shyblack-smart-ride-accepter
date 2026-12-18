// Local gate in front of the temporary tunnel (TEST E2E only).
// Forwards exactly one path — POST /razorpayWebhook — to the Functions
// emulator's TEST webhook, byte for byte (signature verification needs the
// raw body). Everything else gets 404, so the tunnel never exposes the
// emulator's callables, the LIVE webhook, or the Auth/Firestore emulators.
//
//   node tools/autopay-e2e/webhook-gate.mjs   (listens on 127.0.0.1:8787)
import http from "node:http";

const TARGET = "/shyblack-trading-intelli-3ce5b/asia-south1/razorpayWebhook";
const FORWARD_HEADERS = ["content-type", "x-razorpay-signature", "x-razorpay-event-id", "user-agent"];

http
  .createServer((req, res) => {
    if (req.method !== "POST" || req.url !== "/razorpayWebhook") {
      res.writeHead(404).end();
      return;
    }
    const chunks = [];
    req.on("data", (c) => chunks.push(c));
    req.on("end", () => {
      const body = Buffer.concat(chunks);
      const headers = { "content-length": body.length };
      for (const h of FORWARD_HEADERS) if (req.headers[h]) headers[h] = req.headers[h];
      const up = http.request(
        { host: "127.0.0.1", port: 5001, path: TARGET, method: "POST", headers },
        (r) => {
          let out = "";
          r.on("data", (c) => (out += c));
          r.on("end", () => {
            console.log(new Date().toISOString(), "webhook", r.statusCode, out.slice(0, 80));
            res.writeHead(r.statusCode ?? 502, { "content-type": "application/json" }).end(out);
          });
        },
      );
      up.on("error", () => res.writeHead(502).end());
      up.end(body);
    });
  })
  .listen(8787, "127.0.0.1", () => console.log("webhook gate on 127.0.0.1:8787 ->", TARGET));
