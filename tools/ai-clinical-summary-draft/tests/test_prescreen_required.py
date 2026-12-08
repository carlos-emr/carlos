# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""The pre-screen must be provable: a host that sends "prescreen": "required" gets the pre-screen's counts back, is told with a
fixed code when the safety check could not complete, and a gateway whose pre-screen is off refuses it. A host that sends nothing
gets exactly the response it always did (the contract both ways). FAKE data only; the classifier is a stand-in."""
import copy
from http.server import HTTPServer
import json
from pathlib import Path
import sys
import threading
import unittest
from urllib.error import HTTPError
from urllib.request import ProxyHandler, Request, build_opener

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import document_summary as document
import openrouter_agent as agent
import prescreen
import test_document_summary as base   # the module, not its TestCase class: discovery would run that class a second time

CLASSIFIER_SCHEMA_REQUIRED = ["sentences"]


class PrescreenRequiredTest(unittest.TestCase):
    def setUp(self):
        base.DocumentSummaryTest.setUp(self)      # a FAKE committed note, the request, a stand-in summariser
        self.classifier = 'clean'
        self.config = dict(self.config, prescreen=True)
        self.gateway = agent.Gateway(self.config, transport=self.transport)
        self.required = dict(self.request, prescreen='required')

    def transport(self, config, endpoint, payload):
        self.calls.append(copy.deepcopy(payload))
        required = payload['response_format']['json_schema']['schema']['required']
        if required == CLASSIFIER_SCHEMA_REQUIRED:
            if self.classifier == 'raise':
                raise agent.UpstreamError('fixed upstream failure')
            if self.classifier == 'deadline':
                raise agent.DeadlineExceeded('fixed deadline')
            if self.classifier == 'garbage':
                body = {'not': 'an answer'}
            else:
                sentences = json.loads(prescreen.unfence(payload['messages'][1]['content']))['sentences']
                body = {'sentences': [{'id': item['id'], 'kind': 'clinical'} for item in sentences]}
        else:
            body = {'issues': []} if required == ['issues'] else self.raw_output
        return {'model': self.model, 'choices': [{'finish_reason': 'stop', 'message': {'content': json.dumps(body)}}]}

    def classifier_calls(self):
        return [call for call in self.calls
                if call['response_format']['json_schema']['schema']['required'] == CLASSIFIER_SCHEMA_REQUIRED]

    def test_required_response_carries_the_counts_of_a_pre_screen_that_ran(self):
        response = self.gateway.run_document(self.required)
        self.assertEqual({'contract_version', 'request_id', 'status', 'output', 'prescreen'}, set(response))
        counts = response['prescreen']
        self.assertEqual({'sentences', 'calls', 'flagged', 'wrapped'}, set(counts))
        self.assertGreater(counts['sentences'], 0)
        self.assertGreaterEqual(counts['calls'], 1)
        self.assertEqual(len(self.classifier_calls()), counts['calls'])
        self.assertEqual(0, counts['flagged'])
        self.assertTrue(all(type(value) is int for value in counts.values()))
        self.assertEqual(self.required['request_id'], response['request_id'])

    def test_a_request_without_the_field_gets_exactly_the_old_response(self):
        # Old CARLOS against this gateway: it checks the response's exact field set, so no extra key may appear.
        response = self.gateway.run_document(self.request)
        self.assertEqual({'contract_version', 'request_id', 'status', 'output'}, set(response))

    def test_only_the_word_required_is_accepted_in_the_request(self):
        document.validate_request(self.required, self.gateway.allowed.notes, self.config['request_bytes'])
        for bad in ('optional', 'Required', True, None, 1, ['required']):
            with self.subTest(value=bad), self.assertRaises(ValueError):
                document.validate_request(dict(self.request, prescreen=bad), self.gateway.allowed.notes,
                                          self.config['request_bytes'])
        with self.assertRaises(ValueError):
            document.validate_request(dict(self.request, screen='required'), self.gateway.allowed.notes,
                                      self.config['request_bytes'])

    def test_required_but_the_gateways_pre_screen_is_off_refuses_before_any_model_call(self):
        gateway = agent.Gateway(dict(self.config, prescreen=False), transport=self.transport)
        with self.assertRaises(prescreen.PrescreenFailed) as raised:
            gateway.run_document(self.required)
        self.assertEqual('off', raised.exception.reason)
        self.assertEqual([], self.calls)
        # Not required: an off pre-screen is the old, unscreened behaviour, answered as before.
        self.assertEqual({'contract_version', 'request_id', 'status', 'output'},
                         set(gateway.run_document(self.request)))

    def test_every_failure_of_the_classifier_refuses_with_a_fixed_reason_and_no_summary(self):
        for mode, reason in (('garbage', 'answer'), ('raise', 'call'), ('deadline', 'deadline')):
            self.calls.clear()
            self.classifier = mode
            with self.subTest(mode=mode), self.assertRaises(prescreen.PrescreenFailed) as raised:
                self.gateway.run_document(self.required)
            self.assertEqual(reason, raised.exception.reason)
            self.assertEqual(len(self.calls), len(self.classifier_calls()))   # the summariser was never asked
            self.assertNotIn(self.body[:40], str(raised.exception))

    def test_screen_or_fail_maps_each_failure_to_one_fixed_word(self):
        def failing(error):
            def complete(*_args, **_kwargs):
                raise error
            return complete
        candidates = {'1': 'Plain sentence.'}
        payload = lambda prompt, content, schema, **kw: {}   # noqa: E731
        for error, reason in ((ValueError('x'), 'answer'), (OSError('x'), 'call'), (agent.UpstreamError('x'), 'call'),
                              (agent.DeadlineExceeded('x'), 'deadline')):
            with self.subTest(error=type(error).__name__), self.assertRaises(prescreen.PrescreenFailed) as raised:
                prescreen.screen_or_fail(payload, failing(error), candidates)
            self.assertEqual(reason, raised.exception.reason)
            self.assertIsNone(raised.exception.__cause__)    # nothing of the upstream's message leaves

    def test_http_answers_the_distinguishable_codes(self):
        server = HTTPServer(('127.0.0.1', 0), agent.handler_for(self.gateway))
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        opener = build_opener(ProxyHandler({}))
        url = f'http://127.0.0.1:{server.server_port}{document.PATH}'

        def post(request):
            return opener.open(Request(url, data=json.dumps(request).encode(), headers={'Content-Type': 'application/json'}))

        try:
            with post(self.required) as response:
                body = json.load(response)
            self.assertEqual({'sentences', 'calls', 'flagged', 'wrapped'}, set(body['prescreen']))
            with post(self.request) as response:
                self.assertNotIn('prescreen', json.load(response))
            for mode, status, expected in (('garbage', 422, {'error': 'prescreen_failed', 'reason': 'answer'}),
                                           ('raise', 422, {'error': 'prescreen_failed', 'reason': 'call'}),
                                           ('deadline', 504, {'error': 'deadline'})):
                self.classifier = mode
                with self.subTest(mode=mode), self.assertRaises(HTTPError) as raised:
                    post(self.required)
                self.assertEqual(status, raised.exception.code)
                self.assertEqual(expected, json.loads(raised.exception.read()))
                raised.exception.close()
            self.classifier = 'clean'
            self.gateway.config['prescreen'] = False
            with self.assertRaises(HTTPError) as raised:
                post(self.required)
            self.assertEqual(422, raised.exception.code)
            self.assertEqual({'error': 'prescreen_failed', 'reason': 'off'}, json.loads(raised.exception.read()))
            raised.exception.close()
        finally:
            server.shutdown()
            server.server_close()
            thread.join()


if __name__ == '__main__':
    unittest.main()
