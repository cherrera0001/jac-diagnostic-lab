#!/usr/bin/env python3
"""Barrido de solo lectura de DIDs UDS (servicio 22) para encontrar datos propios de la ECU.

  did_scan.py ecus                       busca que modulos responden (22 F190 a cada direccion)
  did_scan.py scan --tx 7E0 [--ranges 0000-0FFF,F000-F2FF]   lee DIDs y guarda los que responden
Solo envia 22 XXXX (lectura) y ATSH/ATST/ATH. No escribe, no borra, no cambia de sesion.
"""
import argparse, asyncio, json, re, time
from datetime import datetime
from pc_obd import connect


def classify(resp):
    lines = [l for l in resp.split("\n") if l.strip()]
    if not lines:
        return None, None, []
    t = lines[0].split()
    try:
        pci = int(t[1], 16)
    except Exception:
        return None, None, lines
    d = t[2:2 + (pci & 15)] if pci >> 4 == 0 else t[3:] if pci >> 4 == 1 else t[2:]
    return t[0], [int(x, 16) for x in d if re.fullmatch(r"[0-9A-Fa-f]{2}", x)], lines


async def setup(elm, tx):
    await elm.cmd("ATSP6")
    await elm.cmd("ATS1")
    await elm.cmd("ATH1")
    await elm.cmd("ATCAF1")
    await elm.cmd(f"ATSH{tx}")


async def do_ecus(a):
    c, e = await connect(a.addr)
    found = {}
    try:
        await setup(e, "7E0")
        await e.cmd("ATST19")
        for tx in list(range(0x7E0, 0x7E8)) + list(range(0x700, 0x7E0)):
            await e.cmd(f"ATSH{tx:03X}")
            r = await e.cmd("22F190", 2)
            rid, d, lines = classify(r)
            if rid and "NO DATA" not in r and "ERROR" not in r.upper():
                found[f"{tx:03X}"] = {"resp_id": rid, "data": d, "raw": lines[:3]}
                print(f"  TX {tx:03X} -> {rid}: {' '.join(f'{x:02X}' for x in d)}")
        json.dump(found, open("ecus.json", "w"), indent=1)
        print("Modulos que responden:", list(found) or "ninguno")
    finally:
        await c.disconnect()


async def do_scan(a):
    c, e = await connect(a.addr)
    hits = {}
    n = 0
    t0 = time.time()
    try:
        await setup(e, a.tx)
        await e.cmd("ATST19")
        for rg in a.ranges.split(","):
            lo, hi = (int(x, 16) for x in rg.split("-"))
            for did in range(lo, hi + 1):
                r = await e.cmd(f"22{did:04X}", 2)
                n += 1
                want = f"{int(a.tx, 16) + 8:03X}"  # ignorar tramas de otros IDs que cuelan en la 1.a peticion
                r = "\n".join(l for l in r.split("\n") if l.split()[:1] == [want])
                rid, d, lines = classify(r)
                if d and d[0] == 0x62:
                    hits[f"{did:04X}"] = [l for l in lines]
                    print(f"  DID {did:04X}: {' | '.join(lines)}", flush=True)
                if n % 256 == 0:
                    print(f"  ...{did:04X} ({n} consultados, {len(hits)} con datos, {int(time.time()-t0)} s)", flush=True)
        out = f"dids-{a.tx}-{datetime.now():%Y%m%d-%H%M%S}.json"
        json.dump(hits, open(out, "w"), indent=1)
        print(f"Listo: {len(hits)} DIDs legibles en {a.tx}. Guardado {out}")
    finally:
        await c.disconnect()


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--addr", default="AA:BB:CC:12:22:33")
    s = p.add_subparsers(dest="c", required=True)
    s.add_parser("ecus").set_defaults(f=do_ecus)
    sc = s.add_parser("scan"); sc.add_argument("--tx", default="7E0")
    sc.add_argument("--ranges", default="F100-F1FF,0000-03FF"); sc.set_defaults(f=do_scan)
    a = p.parse_args(); asyncio.run(a.f(a))


if __name__ == "__main__":
    main()
