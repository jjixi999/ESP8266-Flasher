#!/bin/sh
# Copies Espressif's ESP8266 flasher stub (esp-flasher-stub, Apache-2.0 OR MIT) out of the esptool package.
set -e
python3 - <<'PY'
import json, pathlib, shutil, esptool
root = pathlib.Path(esptool.__file__).parent / "targets" / "stub_flasher"
print("esptool", esptool.__version__, [str(p.relative_to(root)) for p in root.rglob("*8266*")])
src = root / "2" / "esp8266.json"
assert all(k in json.loads(src.read_text()) for k in ("entry", "text", "text_start", "data", "data_start"))
out = pathlib.Path("app/src/main/assets/stub")
out.mkdir(parents=True, exist_ok=True)
shutil.copy(src, out / "esp8266.json")
PY
