#!/usr/bin/env python3
"""Check the explicit UI delivery manifest, local documentation links and staged scope."""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
from urllib.parse import unquote, urlsplit


def check(root: Path, baseline: Path | None = None, staged: bool = False) -> dict:
    manifest = json.loads((root / 'docs/design/ui-delivery-scope.json').read_text())
    files = {p for group in manifest['groups'].values() for p in group}
    allowed_workflow = manifest['workflow_paths']
    errors: list[str] = []
    tracked = set(subprocess.check_output(['git', 'ls-files', '-z'], cwd=root).decode().split('\0'))
    for name in sorted(files):
        path = root / name
        if not path.is_file():
            errors.append(f'missing: {name}')
            continue
        if path.suffix == '.json':
            json.loads(path.read_text())
        if path.suffix != '.md':
            continue
        content = re.sub(r'```.*?```', '', path.read_text(), flags=re.S)
        for raw in re.findall(r'!?\[[^\]]*\]\(([^)]+)\)', content):
            target = raw.strip().strip('<>')
            if not target or target.startswith('#') or urlsplit(target).scheme:
                continue
            linked = (path.parent / unquote(target.split('#', 1)[0])).resolve()
            if not linked.exists():
                errors.append(f'broken link: {name} -> {target}')
                continue
            if linked.is_file() and linked.is_relative_to(root):
                relative = linked.relative_to(root).as_posix()
                if relative not in files and relative not in tracked and not any(linked.is_relative_to(root / p) for p in allowed_workflow):
                    errors.append(f'untracked link outside delivery: {name} -> {relative}')
    preserved = 0
    if baseline:
        previous = json.loads(baseline.read_text())['files']
        for name, digest in previous.items():
            if name in files or any((root / name).is_relative_to(root / p) for p in allowed_workflow):
                continue
            path = root / name
            if not path.is_file() or hashlib.sha256(path.read_bytes()).hexdigest() != digest:
                errors.append(f'unrelated baseline changed: {name}')
            else:
                preserved += 1
    staged_files: list[str] = []
    if staged:
        staged_files = [p for p in subprocess.check_output(['git', 'diff', '--cached', '--name-only', '-z'], cwd=root).decode().split('\0') if p]
        for name in staged_files:
            if name not in files and not any((root / name).is_relative_to(root / p) for p in allowed_workflow):
                errors.append(f'staged outside delivery: {name}')
            if name in files and name != '.gitignore':
                indexed = subprocess.check_output(['git', 'show', ':' + name], cwd=root)
                expected = (root / name).read_bytes()
                if Path(name).suffix in {'.md', '.txt', '.json', '.yaml', '.yml', '.html', '.css', '.ts', '.vue', '.py'}:
                    expected = expected.replace(b'\r\n', b'\n')
                if indexed != expected:
                    errors.append(f'staged content differs from reviewed file: {name}')
        diff = subprocess.run(['git', 'diff', '--cached', '--check'], cwd=root, capture_output=True, text=True)
        if diff.returncode:
            errors.append('staged whitespace check: ' + diff.stdout[:2000])
    return {'result': 'passed' if not errors else 'failed', 'manifest_files': len(files), 'preserved_files': preserved, 'staged_files': len(staged_files), 'errors': errors}


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--baseline', type=Path)
    parser.add_argument('--staged', action='store_true')
    args = parser.parse_args()
    result = check(Path(__file__).resolve().parents[1], args.baseline, args.staged)
    print(json.dumps(result, ensure_ascii=False, indent=2))
    raise SystemExit(result['result'] != 'passed')
