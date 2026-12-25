#!/usr/bin/env python3
"""Real local REST + outbox/Kafka verification; emits no tokens or passwords.
Run from the server repository root. Native UI checks are separate.
"""
import argparse
import datetime
import json
from pathlib import Path
import secrets
import subprocess
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid

ROOT = Path(__file__).resolve().parents[1]
COMPOSE = ['docker', 'compose', '-f', str(ROOT / 'compose.yaml')]


def command(*args):
    p = subprocess.run(COMPOSE + list(args), capture_output=True, text=True, timeout=30, check=True)
    return p.stdout.strip()


def metrics():
    dlq = command('exec', '-T', 'kafka', '/opt/kafka/bin/kafka-get-offsets.sh', '--bootstrap-server', 'localhost:9092',
                  '--topic', 'library.entry-changed.v1.dlq', '--time', '-1')
    lag = command('exec', '-T', 'kafka', '/opt/kafka/bin/kafka-consumer-groups.sh', '--bootstrap-server', 'localhost:9092',
                  '--group', 'catalog-ratings-v1', '--describe')
    pending = int(command('exec', '-T', 'postgres', 'psql', '-U', 'postgres', '-d', 'library', '-Atc',
                          'SELECT count(*) FROM library.outbox WHERE published_at IS NULL'))
    return dict(dlq=dlq.splitlines(), consumer=lag.splitlines(), outbox_pending=pending)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--metrics-only', action='store_true')
    args = parser.parse_args()
    report = dict(timestamp=datetime.datetime.now(datetime.timezone.utc).isoformat())
    before = metrics()
    report['before'] = before
    if args.metrics_only:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(json.dumps(report, indent=2, ensure_ascii=False) + '\n')
        print('Metrics saved:', args.output)
        return
    def api(method, path, body=None, token=None, expected=200):
        headers = {'Content-Type': 'application/json'}
        if token:
            headers['Authorization'] = 'Bearer ' + token
        req = urllib.request.Request('http://127.0.0.1:8080' + path, method=method, headers=headers,
                                     data=None if body is None else json.dumps(body).encode())
        try:
            response = urllib.request.urlopen(req, timeout=15)
        except urllib.error.HTTPError as error:
            response = error
        with response:
            raw = response.read()
            data = json.loads(raw) if raw else None
            assert response.status == expected, (method, path, response.status, expected)
            return data
    def account():
        email = 'after-hours-' + uuid.uuid4().hex + '@example.com'
        password = secrets.token_urlsafe(24)
        api('POST', '/api/v1/identity/register', dict(email=email, password=password, displayName='After Hours E2E'), expected=201)
        return api('POST', '/api/v1/identity/login', dict(email=email, password=password))['accessToken']
    token, other = account(), account()
    external = api('GET', '/api/v1/catalog/external/ANILIST?query=Frieren&type=ANIME', token=token)
    candidate = next(item for item in external if item['totalUnits'] and item['totalUnits'] > 1)
    path = '/api/v1/catalog/external/ANILIST/' + urllib.parse.quote(candidate['externalId'], safe='') + '/import?type=ANIME'
    media = api('POST', path, token=token)
    assert api('POST', path, token=token)['id'] == media['id']
    report['live_anilist'] = dict(id=media['id'], externalId=media['externalId'], title=media['title'], totalUnits=media['totalUnits'])
    # Missing TMDB credentials is recorded, never represented as live-provider success.
    tmdb_configured = command('exec', '-T', 'catalog', 'sh', '-c', 'test -n "$TMDB_ACCESS_TOKEN" && echo yes || echo no') == 'yes'
    if tmdb_configured:
        results = api('GET', '/api/v1/catalog/external/TMDB?query=Interstellar&type=MOVIE', token=token)
        movie = results[0]
        imported = api('POST', '/api/v1/catalog/external/TMDB/' + urllib.parse.quote(movie['externalId'], safe='') + '/import?type=MOVIE', token=token)
        assert imported['totalUnits'] == 1
        report['live_tmdb'] = 'passed'
    else:
        result = api('GET', '/api/v1/catalog/external/TMDB?query=Interstellar&type=MOVIE', token=token, expected=503)
        assert result['code'] == 'provider_not_configured'
        report['live_tmdb'] = 'BLOCKED: TMDB_ACCESS_TOKEN is absent; explicit 503 verified'
    media_id = media['id']
    favorite = '/api/v1/library/favorites/' + media_id
    api('PUT', favorite, expected=401)
    for _ in range(2):
        assert api('PUT', favorite, token=token)['favorite']
    assert not api('GET', favorite, token=other)['favorite']
    api('DELETE', favorite, token=other, expected=204)
    assert api('GET', favorite, token=token)['favorite']
    entry = api('POST', '/api/v1/library/items', dict(mediaId=media_id), token, expected=201)
    entry_path = '/api/v1/library/items/' + entry['id']
    base_count = media['ratingsCount']
    api('PATCH', entry_path, dict(version=entry['version'], progress=1, rating=8), token)
    def projection(count):
        deadline = time.monotonic() + 30
        while time.monotonic() < deadline:
            result = api('GET', '/api/v1/catalog/items/' + media_id)
            if result['ratingsCount'] == count:
                return result
            time.sleep(.25)
        raise AssertionError('Kafka rating projection did not converge')
    rated = projection(base_count + 1)
    assert rated['communityRating'] is not None
    api('DELETE', entry_path, token=token, expected=204)
    projection(base_count)
    assert api('GET', favorite, token=token)['favorite']
    assert any(item['mediaId'] == media_id for item in api('GET', '/api/v1/library/favorites', token=token))
    for _ in range(2):
        api('DELETE', favorite, token=token, expected=204)
    assert not api('GET', favorite, token=token)['favorite']
    after = metrics()
    assert before['dlq'] == after['dlq'], 'Successful flow added DLQ records'
    assert after['outbox_pending'] == 0
    rows = [line.split() for line in after['consumer'] if 'library.entry-changed.v1' in line]
    assert rows and all(row[5] == '0' for row in rows), 'Consumer lag is not zero'
    report.update(after=after, rest_favorites='passed', kafka_rating_and_delete='passed', dlq_delta=0)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(report, indent=2, ensure_ascii=False) + '\n')
    print('Real REST/favorites/AniList/Kafka checks passed. TMDB:', report['live_tmdb'])


if __name__ == '__main__':
    main()
