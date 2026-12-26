"""Verification-script regressions: cached results never count as a fresh TMDB import."""
import datetime
import importlib.util
from pathlib import Path
import unittest
import urllib.parse

spec=importlib.util.spec_from_file_location('verify_redesign',Path(__file__).with_name('verify-redesign.py'))
verify=importlib.util.module_from_spec(spec);spec.loader.exec_module(verify)


class FreshTmdbVerificationTest(unittest.TestCase):
    def fixture(self, stale=False, only_cached=False):
        items=[dict(id='old-movie',provider='TMDB',type='MOVIE',externalId='1')]
        calls=[]
        def api(method,path,**kwargs):
            calls.append((method,path))
            if path.startswith('/api/v1/catalog/items?'):return list(items)
            if path.startswith('/api/v1/catalog/items/'):
                return next(m for m in items if m['id']==path.rsplit('/',1)[1])
            if method=='GET':
                kind=urllib.parse.parse_qs(urllib.parse.urlsplit(path).query)['type'][0]
                return [dict(externalId='movie:1',type=kind)] if only_cached else ([dict(externalId='movie:1',type=kind),dict(externalId='movie:2',type=kind)] if kind=='MOVIE' else [dict(externalId='tv:3',type=kind)])
            kind=urllib.parse.parse_qs(urllib.parse.urlsplit(path).query)['type'][0]
            ref=urllib.parse.unquote(path.split('/')[-2])
            existing=next((m for m in items if m['externalId']==ref and m['type']==kind),None)
            if existing:return existing
            item=dict(id='fresh-'+kind,provider='TMDB',type=kind,externalId=ref,title='Title',totalUnits=1 if kind=='MOVIE' else 26,
                      createdAt='2000-01-01T00:00:00Z' if stale else datetime.datetime.now(datetime.timezone.utc).isoformat())
            items.append(item);return item
        return api,calls

    def test_skips_cached_reference_and_verifies_both_types(self):
        api,calls=self.fixture()
        report=verify.verify_fresh_tmdb(api,'fixture')
        self.assertEqual(set(report),{'MOVIE','SERIES'})
        self.assertEqual(report['MOVIE']['externalId'],'movie:2')
        self.assertFalse(any(method=='POST' and 'movie%3A1/' in path for method,path in calls))
        self.assertTrue(all(result['persisted_reload'] for result in report.values()))

    def test_old_timestamp_does_not_count_as_fresh_success(self):
        api,_=self.fixture(stale=True)
        with self.assertRaisesRegex(AssertionError,'older cached'):verify.verify_fresh_tmdb(api,'fixture')

    def test_only_cached_candidates_fail_instead_of_claiming_success(self):
        api,_=self.fixture(only_cached=True)
        with self.assertRaisesRegex(AssertionError,'No previously absent'):verify.verify_fresh_tmdb(api,'fixture')


if __name__=='__main__':unittest.main()
