#!/usr/bin/env python3
"""Build a deterministic, data-only TerraT demo plugin."""
from pathlib import Path
import json
import zipfile

manifest = {
    "id": "hello_terrat",
    "name": "Hello TerraT",
    "version": "1.0.0",
    "author": "TerraT",
    "description": "Заменяет приветствие в меню TerraT. Включи плагин и перезапусти приложение.",
    "target_version": "*"
}
hooks = [{
    "class": "dev.terra.t.Greeting",
    "method": "text",
    "type": "replace",
    "value": "string:Привет из Hello TerraT! Плагин работает."
}]
target = Path(__file__).with_name("hello_terrat.tph")
with zipfile.ZipFile(target, "w") as archive:
    for name, payload in (("manifest.json", manifest), ("hooks.json", hooks)):
        archive.writestr(zipfile.ZipInfo(name), json.dumps(payload, ensure_ascii=False, indent=2).encode())
print(target)
