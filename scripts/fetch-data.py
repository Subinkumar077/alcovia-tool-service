#!/usr/bin/env python3
"""Optional prefetch: keep the official data unmodified and commit it with your submission."""
import json
from pathlib import Path
from urllib.request import urlopen
BASE = 'https://raw.githubusercontent.com/gaurav-alcovia/sde-intern-take-home/main/data/'
root = Path(__file__).resolve().parents[1] / 'data'
root.mkdir(exist_ok=True)
for name in ('students','parents','coaches','roadmaps','sessions','progress_logs','faqs','meta','sample_calls'):
    path = root / (name+'.json')
    if not path.exists():
        with urlopen(BASE+path.name, timeout=30) as response:
            content = response.read()
        json.loads(content)
        path.write_bytes(content)
    print(path.name)
