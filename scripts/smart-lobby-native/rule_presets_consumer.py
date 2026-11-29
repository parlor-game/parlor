"""Verify the exact installed Android preset flow across a process restart."""
import json
import os
from pathlib import Path
import re
import subprocess
import time

from ui_sdk import LiveUI

ROOT = Path(os.environ['RUNNER_TEMP'])
PROOF = ROOT / 'parlor-proof'
APP = os.environ['APP_ID']
REPORT = {'platform': 'android', 'transport': 'local', 'status': 'FAIL', 'milestones': []}


def action(ui, command, payload=None):
    reply = ui.action(command, payload or {})
    if not reply['ok']:
        raise RuntimeError(f"{command} returned {reply['error']['code']}")
    return reply['result']


def observe(ui, layout=False):
    return action(ui, 'tree.snapshot', {'format': 'full' if layout else 'compact',
                                       'force_refresh': True, 'limit': 350})


def labels(node):
    for key in ('label', 'name', 'text', 'value'):
        label = (node.get(key) or '').translate(dict.fromkeys(range(0x2066, 0x206A))).strip()
        yield label
        yield from re.split(r', | · ', label)


def matches(node, pattern):
    return any(re.fullmatch(pattern, name, re.I) for name in labels(node))


def scroll(ui, direction='down'):
    action(ui, 'element.scroll', {'selector': {'role': 'scrollarea'}, 'direction': direction,
                                  'distance': 0.54, 'settle': 'fast'})


def wait(ui, pattern, *, scroll_count=0, actionable=False):
    for attempt in range(scroll_count + 10):
        nodes = observe(ui)['nodes']
        for node in nodes:
            eligible = node.get('pinned_ref') and not {'disabled', 'occluded'}.intersection(node.get('states', []))
            if matches(node, pattern) and (not actionable or eligible):
                return node
        if attempt < scroll_count:
            scroll(ui)
    codes = re.compile(r"\b[ABCDEFGHJKLMNPQRSTUVWXYZ23456789]{6}\b")
    text = observe(ui).get("text", "")
    (PROOF / 'last-observation.txt').write_text(codes.sub('[room-code]', text))
    raise AssertionError(f'Visible control did not settle: {pattern}')


def press(ui, pattern, scroll_count=0):
    node = wait(ui, pattern, scroll_count=scroll_count, actionable=True)
    action(ui, 'element.click', {'ref': node['pinned_ref'], 'settle': 'fast', 'return_diff': True})


def press_visible_control(ui, label):
    nodes = observe(ui, layout=True)['nodes']
    candidates = [n for n in nodes if matches(n, re.escape(label)) and n.get('visible') and n.get('enabled') and n.get('bounds')]
    assert candidates, f'Missing geometry for {label}'
    size = action(ui, 'device.info')['viewport']
    b = max((n['bounds'] for n in candidates), key=lambda b: b['width'] * b['height'])
    x, y = b['x'] + b['width'] // 2, b['y'] + b['height'] // 2
    assert 12 < x < size['width'] - 12 and 42 < y < size['height'] - 42, f'Clipped control: {label}'
    action(ui, 'pointer.click', {'x': x, 'y': y, 'settle': 'fast', 'return_diff': True})


def open_dominoes(ui):
    press(ui, 'Egyptian Dominoes|Open Egyptian Dominoes', scroll_count=7)
    wait(ui, 'GAME SETUP')
    press(ui, 'Host a room', scroll_count=3)
    for _ in range(10):
        nodes = observe(ui)['nodes']
        if any(matches(node, 'Your name') for node in nodes):
            break
        for label in ('Continue', 'Allow|Allow while using the app'):
            if any(matches(node, label) and node.get('pinned_ref') for node in nodes):
                press(ui, label)
                break
    press(ui, 'Your name')
    action(ui, 'text.insert', {'text': 'AndroidQA', 'settle': 'fast'})
    action(ui, 'keyboard.dismiss')
    wait(ui, 'AndroidQA')
    press(ui, 'Continue to Table', scroll_count=3)
    wait(ui, 'Hosted by AndroidQA')


def run(ui):
    assert ui.identify()['target'] == 'android'
    REPORT['driver'] = action(ui, 'device.info')['driver']
    open_dominoes(ui)
    REPORT['milestones'].append('Opened the Egyptian Dominoes host lobby')
    wait(ui, 'Draw', scroll_count=8)
    press_visible_control(ui, 'Draw')
    action(ui, 'element.scroll_to_end', {'selector': {'role': 'scrollarea'}, 'direction': 'vertical', 'max_scrolls': 6})
    wait(ui, 'Restore default rules')
    press_visible_control(ui, 'Save these rules')
    wait(ui, 'Load saved rules')
    (PROOF / 'saved-draw-rules.png').write_bytes(ui.screenshot())
    REPORT['milestones'].append('Saved Draw rules from the installed lobby')
    before = action(ui, 'app.status', {'id': APP})['pid']
    action(ui, 'app.restart', {'id': APP})
    ready = ui.wait_ready(APP, timeout_ms=30000, require_tree=True)
    assert ready['ok'] and ready['result']['ready']
    after = action(ui, 'app.status', {'id': APP})['pid']
    assert before and after and before != after
    REPORT['process'] = {'before': before, 'after': after}
    open_dominoes(ui)
    action(ui, 'element.scroll_to_end', {'selector': {'role': 'scrollarea'}, 'direction': 'vertical', 'max_scrolls': 6})
    wait(ui, 'Load saved rules')
    view = observe(ui)['nodes']
    assert not any(matches(node, 'Restore default rules') for node in view)
    (PROOF / 'saved-rules-after-restart.png').write_bytes(ui.screenshot())
    REPORT['milestones'].append('Saved rules remained in a fresh default lobby after process restart')
    press_visible_control(ui, 'Delete saved rules')
    assert not any(matches(node, 'Load saved rules') for node in observe(ui)['nodes'])
    REPORT['milestones'].append('Deleting the saved rules removed the Load control')
    REPORT['status'] = 'PASS'


def main():
    pin = subprocess.check_output(['git', '-C', os.environ['LAN_UI_DIR'], 'rev-parse', 'HEAD'], text=True).strip()
    assert pin == 'adf005cbd7adb3c150e1eaa326b145e4aa85d939'
    REPORT['controller_sha'] = pin
    deadline = time.monotonic() + 240
    while time.monotonic() < deadline:
        profiles = list(ROOT.glob('ui-session-*/connection.json'))
        if len(profiles) == 1:
            break
        time.sleep(0.4)
    else:
        raise TimeoutError('The runner-local controller was never published')
    ui = LiveUI.open(profiles[0], ROOT / 'uita-consumer.token')
    try:
        run(ui)
    finally:
        ui.close_session()


try:
    main()
except Exception as error:
    REPORT['failure_type'] = type(error).__name__
    if isinstance(error, (AssertionError, RuntimeError, TimeoutError)):
        REPORT['failure'] = str(error)
    raise
finally:
    (PROOF / 'consumer-result.json').write_text(json.dumps(REPORT, indent=2) + '\n')
