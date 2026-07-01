#!/usr/bin/env node
/**
 * Minimal stub backend for the Context-Aware AI Debugger SDK (Phase B).
 *
 * Accepts `POST /reports` with a JSON report body and stores each one under
 * `backend/received/`. Zero dependencies — run it with `node server.js`.
 *
 * This is only a test target so the on-device upload pipeline can be exercised
 * end-to-end; it is NOT a production backend (no auth checks, no TLS, no DB).
 */
const http = require("http");
const fs = require("fs");
const path = require("path");

const PORT = process.env.PORT || 8080;
const OUT_DIR = path.join(__dirname, "received");
fs.mkdirSync(OUT_DIR, { recursive: true });

const server = http.createServer((req, res) => {
  if (req.method === "POST" && req.url === "/reports") {
    let body = "";
    req.on("data", (chunk) => {
      body += chunk;
    });
    req.on("end", () => {
      const auth = req.headers["authorization"] || "(none)";
      let report;
      try {
        report = JSON.parse(body);
      } catch (e) {
        res.writeHead(400, { "Content-Type": "application/json" });
        res.end(JSON.stringify({ error: "invalid json" }));
        console.log(`400  rejected malformed report (${e.message})`);
        return;
      }

      const id = report.id || "unknown";
      const triggerType = report.triggerType || "unknown";
      // Sanitize the id so it can't escape OUT_DIR via path separators.
      const safeId = String(id).replace(/[^A-Za-z0-9_-]/g, "_");
      fs.writeFileSync(path.join(OUT_DIR, `${triggerType}_${safeId}.json`), body);

      res.writeHead(200, { "Content-Type": "application/json" });
      res.end(JSON.stringify({ status: "stored", id }));
      console.log(`200  stored ${triggerType} report ${id}  (auth=${auth})`);
    });
  } else {
    res.writeHead(404, { "Content-Type": "application/json" });
    res.end(JSON.stringify({ error: "not found" }));
  }
});

server.listen(PORT, () => {
  console.log(`AI Debugger stub backend listening on http://0.0.0.0:${PORT}`);
  console.log(`  POST reports to       http://localhost:${PORT}/reports`);
  console.log(`  From the emulator use http://10.0.2.2:${PORT}/reports`);
  console.log(`  Stored reports go to  ${OUT_DIR}`);
});
