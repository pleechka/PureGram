#!/usr/bin/env python3
"""badge-server.py <folder with cert.pem and key.pem> <code of a user>: PureGram's badge list for the check on a virtual phone, https://127.0.0.1:28553"""
import base64
import http.server
import json
import os
import re
import ssl
import sys

FOLDER, FRIEND = sys.argv[1:3]


class Handler(http.server.BaseHTTPRequestHandler):
    def answer(self, status, body=b"{}", tag=None):
        self.send_response(status)
        if tag:
            self.send_header("ETag", tag)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def note(self, text):
        with open(os.path.join(FOLDER, "badges.txt"), "a") as file:
            file.write(text + "\n")

    def do_POST(self):
        body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        if self.path != "/v1/badge":
            return self.answer(200)
        good = re.fullmatch(r"[0-9a-f]{16}", body.get("user", "")) and re.fullmatch(r"[0-9a-f]{32}", body.get("session", "")) and set(body) == {"user", "session", "state"}
        self.note("%s %s %s" % (body.get("state"), body.get("user"), body.get("session")) if good else "bad %s" % body)
        self.answer(200 if good else 400)

    def do_GET(self):
        if self.path == "/updates.json":
            self.note("updates")
            return self.answer(200, json.dumps({"version": 1, "android": {"build": 99999, "version": "99.1", "url": "https://t.me/PureGramChannel", "changes": {"en": ["First change", "Second change"]}}}).encode())
        if self.path != "/v1/badges":
            return self.answer(404)
        same = self.headers.get("If-None-Match") == '"check"'
        self.note("list %d" % (304 if same else 200))
        if same:
            return self.answer(304, b"")
        self.answer(200, json.dumps({"version": 1, "users": base64.b64encode(bytes.fromhex(FRIEND)).decode()}).encode(), '"check"')

    def log_message(self, *_):
        pass


server = http.server.ThreadingHTTPServer(("127.0.0.1", 28553), Handler)
context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
context.load_cert_chain(os.path.join(FOLDER, "cert.pem"), os.path.join(FOLDER, "key.pem"))
server.socket = context.wrap_socket(server.socket, server_side=True)
server.serve_forever()
