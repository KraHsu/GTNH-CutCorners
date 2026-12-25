#!/usr/bin/env python3
"""Run coverage regression helpers in one already-running isolated GTNH JVM.

Requires the CompatHarness from run-local.py. Never connects to the production VM.
"""
import argparse
import json
from pathlib import Path
import shutil
import subprocess
import time

def find_errors(obj, path=''):
    found = []
    if isinstance(obj, dict):
        for k, v in obj.items():
            sub = f'{path}.{k}' if path else k
            if k in ('fixture_error', 'error') and v:
                found.append(f'{sub}={v}')
            else:
                found.extend(find_errors(v, sub))
    elif isinstance(obj, list):
        for i, item in enumerate(obj):
            found.extend(find_errors(item, f'{path}[{i}]'))
    return found

def validate_result(name, result):
    errors = find_errors(result)
    if errors:
        raise SystemExit(f'{name} reported errors: ' + '; '.join(errors))
    status = result.get('status')
    if name == 'CoverageRuntimeChecks':
        if status not in ('passed', 'completed'):
            raise SystemExit(f'{name} failed: status={status} error={result.get("error")}')
        fusion = result.get('fusion') or []
        if len(fusion) < 20 or any(r.get('progress_delta') != r.get('multiplier') or r.get('energy_spent') != 2 for r in fusion):
            raise SystemExit(f'{name} fusion probe mismatch: {fusion}')
        target = result.get('target') or []
        if len(target) != 2 or any(r.get('progress_delta') != r.get('multiplier') for r in target):
            raise SystemExit(f'{name} target probe mismatch: {target}')
        beam = result.get('beam') or []
        if [r.get('progress_after_one_call') for r in beam] != [0, 200]:
            raise SystemExit(f'{name} beam probe mismatch: {beam}')
        cooling = result.get('cooling') or []
        if len(cooling) != 7 or any(r.get('progress_delta') != 5 for r in cooling):
            raise SystemExit(f'{name} cooling probe mismatch: {cooling}')
        hx = result.get('heatExchangers') or []
        if len(hx) != 3 or any(r.get('progress_step') != 5 for r in hx):
            raise SystemExit(f'{name} heatExchangers probe mismatch: {hx}')
        scopes = result.get('scopePolicy') or []
        by_class = {r.get('class'): r.get('configured_progress_step') for r in scopes}
        if len(scopes) != 5 or by_class.get('gregtech.common.tileentities.machines.basic.MTEMiner') != 1 or by_class.get('gregtech.common.tileentities.machines.multi.steam.MTESteamWaterPump') != 1:
            raise SystemExit(f'{name} scopePolicy probe mismatch: {scopes}')
    elif status != 'passed':
        raise SystemExit(f'{name} failed: {result.get("error")}')

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--work', type=Path, required=True)
parser.add_argument('--java', type=Path, required=True, help='JDK java executable')
parser.add_argument('--asm', type=Path, required=True, help='ASM jar for compiling fixture helpers')
parser.add_argument('--run-native', action='store_true', help='Also run the existing primitive/common-machine suite')
args = parser.parse_args()
work = args.work.resolve()
source = Path(__file__).resolve().parent
assert (work/'checks/ready').exists(), 'Start the isolated pack with run-local.py first'
assert not (work/'checks/request.properties').exists(), 'Another helper request is pending'
build = work/'coverage-classes'
if build.exists():
    shutil.rmtree(build)
build.mkdir()
names = ['NativeChecks', 'CoverageRuntimeChecks', 'CoverageFixChecks', 'CoverageExtraChecks', 'CoveragePipelineChecks', 'CoverageAdapterChecks', 'MiningChecks', 'PumpChecks', 'PumpStopChecks', 'RegressionChecks']
subprocess.run([str(args.java.resolve().with_name('javac')), '--release', '8', '-Xlint:-options', '-cp', str(args.asm.resolve()), '-d', str(build)] + [str(source/(name+'.java')) for name in names], check=True)
helper = work/'coverage-suite.jar'
subprocess.run([str(args.java.resolve().with_name('jar')), 'cf', str(helper), '-C', str(build), '.'], check=True)
checks = ['CoverageRuntimeChecks', 'CoverageFixChecks', 'CoverageExtraChecks', 'CoveragePipelineChecks', 'CoverageAdapterChecks', 'MiningChecks', 'PumpChecks', 'PumpStopChecks', 'RegressionChecks']
if args.run_native:
    checks.append('NativeChecks')
results = {}
for name in checks:
    output = work/(name+'.json')
    output.unlink(missing_ok=True)
    Path(str(output)+'.error').unlink(missing_ok=True)
    request = work/'checks/request.tmp'
    request.write_text(f'jar={helper}\noutput={output}\nclass=runtimechecks.{name}\n')
    request.replace(work/'checks/request.properties')
    deadline = time.monotonic()+120
    while not output.exists():
        if Path(str(output)+'.error').exists():
            raise SystemExit(Path(str(output)+'.error').read_text())
        if time.monotonic()>deadline:
            raise SystemExit('Timed out: '+name)
        time.sleep(.25)
    result = json.loads(output.read_text())
    validate_result(name, result)
    results[name] = result
    print(name+': passed', flush=True)
(work/'coverage-suite-results.json').write_text(json.dumps(results, ensure_ascii=False, indent=2)+'\n')
print('Saved '+str(work/'coverage-suite-results.json'))
