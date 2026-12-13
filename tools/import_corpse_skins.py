#!/usr/bin/env python3
"""
一键同步尸体皮肤池脚本：
将任意标准 64x64 玩家皮肤 PNG 放入 src/main/resources/assets/fib_mod/textures/block/corpse_skins/
命名为 corpse_skin_00.png ~ corpse_skin_XX.png，运行本脚本即可自动重新生成全部 6 姿势的子模型与 blockstates。
（如果总数不等于 24，请同步修改 CorpseSkinHelper.SKIN_COUNT。）
"""
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
TEX_DIR = ROOT / 'src/main/resources/assets/fib_mod/textures/block/corpse_skins'
MOD_DIR = ROOT / 'src/main/resources/assets/fib_mod/models/block/corpse'
BS_DIR = ROOT / 'src/main/resources/assets/fib_mod/blockstates'

skins = sorted(TEX_DIR.glob('corpse_skin_*.png'))
assert skins, f"No corpse_skin_*.png found in {TEX_DIR}"
count = len(skins)
MOD_DIR.mkdir(parents=True, exist_ok=True)
BS_DIR.mkdir(parents=True, exist_ok=True)

for pose in range(1, 7):
    variants = {}
    for idx, sp in enumerate(skins):
        stem = sp.stem
        child = {
            "parent": f"fib_mod:block/corpse_{pose}",
            "textures": {
                "0": f"fib_mod:block/corpse_skins/{stem}",
                "particle": f"fib_mod:block/corpse_skins/{stem}",
            }
        }
        (MOD_DIR / f"corpse_{pose}_skin_{idx:02d}.json").write_text(json.dumps(child, indent=2), encoding='utf-8')
        mref = f"fib_mod:block/corpse/corpse_{pose}_skin_{idx:02d}"
        variants[f"facing=north,skin={idx}"] = {"model": mref}
        variants[f"facing=east,skin={idx}"] = {"model": mref, "y": 90}
        variants[f"facing=south,skin={idx}"] = {"model": mref, "y": 180}
        variants[f"facing=west,skin={idx}"] = {"model": mref, "y": 270}
    (BS_DIR / f"corpse_{pose}.json").write_text(json.dumps({"variants": variants}, indent=2), encoding='utf-8')

print(f"Synced {count} skins x 6 poses = {count * 6} models & 6 blockstates. Ensure CorpseSkinHelper.SKIN_COUNT = {count}.")
