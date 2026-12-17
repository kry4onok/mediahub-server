#!/usr/bin/env python3
"""Create a demo account/catalog through the actual REST API; never print/store credentials.

References are a curated snapshot, not a live provider import. Existing data is not overwritten.
"""
import argparse
import getpass
import json
import os
from pathlib import Path
import sys
import urllib.error
import urllib.parse
import urllib.request


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, request, fp, code, message, headers, new_url):
        return None


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", default="http://localhost:8080")
    parser.add_argument("--email", required=True)
    parser.add_argument("--password-env", help="Name of environment variable; omitted: hidden terminal prompt")
    args = parser.parse_args()
    origin = urllib.parse.urlsplit(args.server.strip())
    if (origin.scheme not in ("http", "https") or not origin.hostname or origin.username
            or origin.password or origin.path not in ("", "/") or origin.query or origin.fragment):
        parser.error("Use an origin without credentials, path or query")
    server = args.server.strip().rstrip("/")
    password = os.environ.get(args.password_env, "") if args.password_env else getpass.getpass("Demo account password: ")
    if len(password) < 8 or len(password.encode("utf-8")) > 72:
        parser.error("Password must have at least 8 characters and no more than 72 UTF-8 bytes")
    opener = urllib.request.build_opener(NoRedirect)

    def call(method, path, data=None, token=None):
        headers = {"Content-Type": "application/json"}
        if token:
            headers["Authorization"] = f"Bearer {token}"
        request = urllib.request.Request(server + path, data=None if data is None else json.dumps(data, ensure_ascii=False).encode(), headers=headers, method=method)
        with opener.open(request, timeout=12) as response:
            return json.load(response)

    try:
        call("POST", "/api/v1/identity/register", {"email": args.email, "password": password, "displayName": "Читатель MediaHub"})
    except urllib.error.HTTPError as failure:
        if failure.code != 409:
            raise
    auth = call("POST", "/api/v1/identity/login", {"email": args.email, "password": password})
    password = None
    token = auth["accessToken"]
    path = Path(__file__).resolve().parents[1] / "tools" / "demo-catalog.json"
    entries = json.loads(path.read_text())
    for entry in entries:
        payload = {key: value for key, value in entry.items() if key not in ("source", "episodesSource")}
        try:
            call("POST", "/api/v1/catalog/items", payload, token)
            print("Created:", entry["title"])
        except urllib.error.HTTPError as failure:
            if failure.code != 409:
                raise
            print("Already exists:", entry["provider"], entry["externalId"])
    print("Catalog prepared through real REST. External ratings were not fabricated.")


if __name__ == "__main__":
    try:
        main()
    except (urllib.error.URLError, TimeoutError):
        print("Request failed; a mutation may have been saved. Inspect server data before explicitly rerunning. Credentials were not logged.", file=sys.stderr)
        sys.exit(1)
