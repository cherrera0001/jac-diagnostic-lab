#!/usr/bin/env python3
"""Panel web local (solo lectura): grafica en vivo y guia la secuencia freno/acelerador.

  python web_obd.py [--addr MAC] [--port 8765]   y abrir http://127.0.0.1:8765

Lee RPM, pedal D, pedal E, carga, velocidad y voltaje en UNA sola peticion (01 0C 49 4A 04 0D 42)
para que D y E sean simultaneos. Solo servicio 01: no escribe ni borra nada.
"""
import argparse
import asyncio
import csv
import json
import re
import threading
import time
from datetime import datetime
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

from pc_obd import connect, decode_dtc, supported_pids

HERE = Path(__file__).parent
REQ = "010C49" "4A" "04" "0D" "42"
LENS = {"0C": 2, "49": 1, "4A": 1, "04": 1, "0D": 1, "42": 2}
COLS = ["rpm", "pedal_d", "pedal_e", "carga", "vel", "volt"]

# (fase, texto, segundos, tono)  tono: 1 pitido = suelta/quieto, 2 pitidos = accion
STEPS = (
    [("ralenti", "QUIETO — no toques nada", 10, 1)]
    + [x for i in range(1, 6) for x in (
        ("freno", f"PISA EL FRENO a fondo ({i}/5)", 5, 2),
        ("freno_suelta", f"SUELTA el freno ({i}/5)", 5, 1))]
    + [x for i in range(1, 4) for x in (
        ("acel", f"ACELERA suave a ~2000 rpm ({i}/3)", 5, 2),
        ("acel_suelta", f"SUELTA el acelerador ({i}/3)", 5, 1))]
    + [("ralenti_final", "QUIETO — no toques nada", 10, 1)]
)

S = {"steps": STEPS, "samples": [], "status": "conectando...", "t0": None, "seq_start": None,
     "dtc": None, "stop": False, "csv": None}
LOCK = threading.Lock()


SNIFF_STEPS = (
    [("ralenti", "QUIETO — no toques nada", 8, 1)]
    + [x for i in range(1, 6) for x in (
        ("freno", f"PISA EL FRENO a fondo ({i}/5)", 4, 2),
        ("freno_suelta", f"SUELTA el freno ({i}/5)", 4, 1))]
    + [("ralenti_final", "QUIETO — no toques nada", 6, 1)]
)


def parse(resp: str):
    lines = [l.strip() for l in resp.split("\n") if l.strip()]
    framed = [re.sub(r"[^0-9A-F]", "", l.split(":", 1)[1].upper()) for l in lines if re.match(r"^\d:", l)]
    h = "".join(framed) if framed else "".join(re.sub(r"[^0-9A-F]", "", l.upper()) for l in lines)
    i = h.find("41")
    if i < 0:
        return None
    h, i, out = h, i + 2, {}
    while i + 2 <= len(h):
        pid = h[i:i + 2]
        n = LENS.get(pid)
        if n is None or i + 2 + 2 * n > len(h):
            break
        b = [int(h[i + 2 + 2 * k:i + 4 + 2 * k], 16) for k in range(n)]
        out[pid] = b
        i += 2 + 2 * n
    return out


def decode(d):
    g = lambda k: d.get(k)
    return {
        "rpm": (g("0C")[0] * 256 + g("0C")[1]) / 4 if g("0C") else None,
        "pedal_d": round(g("49")[0] * 100 / 255, 1) if g("49") else None,
        "pedal_e": round(g("4A")[0] * 100 / 255, 1) if g("4A") else None,
        "carga": round(g("04")[0] * 100 / 255, 1) if g("04") else None,
        "vel": g("0D")[0] if g("0D") else None,
        "volt": (g("42")[0] * 256 + g("42")[1]) / 1000 if g("42") else None,
    }


def current_step(now):
    ss = S["seq_start"]
    if ss is None:
        return None
    t = now - ss
    for idx, (fase, txt, dur, tono) in enumerate(S['steps']):
        if t < dur:
            return idx, fase, txt, dur, round(dur - t, 1), tono
        t -= dur
    return None


async def acquire(addr):
    client, elm = await connect(addr)
    S["status"] = "conectado"
    S["t0"] = time.time()
    f = wr = None
    sup = sorted(p for p in await supported_pids(elm) if p not in ("0100", "0120", "0140", "0160", "0180"))
    S["pids"] = sup
    print(f"PIDs soportados ({len(sup)}):", " ".join(p[2:] for p in sup))
    k = 0
    try:
        while not S["stop"]:
            now = time.time()
            d = parse(await elm.cmd(REQ, 2))
            if d is None:
                continue
            v = decode(d)
            st = current_step(now)
            k += 1
            ex = {}
            if sup and k % 3 == 0:  # ademas, una vuelta lenta por TODOS los PIDs soportados (valor crudo)
                pid = sup[(k // 3) % len(sup)]
                ex[pid[2:]] = re.sub(r"[^0-9A-F]", "", (await elm.cmd(pid, 2)).upper())
            row = {"t": round(now - S["t0"], 2), "fase": st[1] if st else "", **v, "extra": json.dumps(ex) if ex else ""}
            with LOCK:
                S["samples"].append(row)
            if S["seq_start"] and st is not None and wr is None:
                S["csv"] = f"captura-web-{datetime.now():%Y%m%d-%H%M%S}.csv"
                f = open(HERE / S["csv"], "w", newline="", encoding="utf-8")
                wr = csv.writer(f)
                wr.writerow(["t_s", "fase"] + COLS + ["extra_pid_crudo"])
            if wr and S["seq_start"]:
                wr.writerow([row["t"], row["fase"]] + [row[c] for c in COLS] + [row["extra"]])
                f.flush()
            if S["seq_start"] and st is None and S["dtc"] is None:
                S["dtc"] = {"almacenados": decode_dtc(await elm.cmd("03", 8), "43"),
                            "pendientes": decode_dtc(await elm.cmd("07", 8), "47")}
                S["status"] = "secuencia terminada"
    finally:
        if f:
            f.close()
        await client.disconnect()


async def sniff(addr):
    """Escucha pasiva del bus (ATH1 + ATMA). No transmite tramas; guarda cada linea con tiempo y fase."""
    client, elm = await connect(addr)
    S["steps"] = SNIFF_STEPS
    S["status"] = "escuchando bus CAN"
    S["t0"] = time.time()
    proto = (await elm.cmd("ATDPN")).strip()
    await elm.cmd("ATH1")
    f = wr = None
    n = 0
    ids = set()
    elm.buf = ""
    await client.write_gatt_char(elm.w, b"ATMA\r", response=False)
    rest = ""
    try:
        while not S["stop"]:
            await asyncio.sleep(0.05)
            txt, elm.buf = rest + elm.buf, ""
            parts = txt.replace(">", "").split("\r")
            rest = parts.pop()
            now = time.time()
            st = current_step(now)
            for line in parts:
                line = line.strip()
                if not line:
                    continue
                n += 1
                if re.fullmatch(r"[0-9A-F]{4,}", line):
                    ids.add(line[:3] if ("6" in proto or "8" in proto) else line[:8])
                if S["seq_start"] and st is not None:
                    if wr is None:
                        S["csv"] = f"can-{datetime.now():%Y%m%d-%H%M%S}.csv"
                        f = open(HERE / S["csv"], "w", newline="", encoding="utf-8")
                        wr = csv.writer(f)
                        wr.writerow(["t_s", "fase", "trama", f"protocolo={proto}"])
                    wr.writerow([round(now - S["t0"], 3), st[1], line])
            if f:
                f.flush()
            S["samples"].append({"t": round(now - S["t0"], 2), "fase": st[1] if st else "", "rpm": None,
                                 "pedal_d": None, "pedal_e": None, "carga": None, "vel": None, "volt": None, "extra": ""})
            if len(S["samples"]) > 3000:
                S["samples"] = S["samples"][-400:]
            S["status"] = f"escuchando bus CAN: {n} tramas, {len(ids)} IDs distintos"
            if S["seq_start"] and st is None and S["dtc"] is None and wr is not None:
                S["dtc"] = {"almacenados": [f"{n} tramas"], "pendientes": [f"{len(ids)} IDs"]}
                S["status"] = "secuencia terminada"
    finally:
        try:
            await client.write_gatt_char(elm.w, b"\r", response=False)
        except Exception:
            pass
        if f:
            f.close()
        await client.disconnect()


DEFAULT_IDS = ["000", "01F", "090", "10B", "10C", "117", "135", "1AC", "1AE", "20B", "215", "21F", "253", "270", "2AB", "2C1", "32A", "517", "23A", "200"]
CYCLES, SECS = 3, 3


INPUTS = (("freno", "EL FRENO", 2), ("embrague", "EL EMBRAGUE", 2), ("acelerador", "EL ACELERADOR (suave, ~2000 rpm)", 1))


def ids_steps(ids):
    st = [("inicio", "Prepárate — motor en ralentí, pies fuera de los pedales", 5, 1)]
    for i in ids:
        for key, nombre, ciclos in INPUTS:
            for c in range(1, ciclos + 1):
                st += [(f"{i}|{key}_pisado", f"PISA {nombre}  (ID {i}, {c}/{ciclos})", SECS, 2),
                       (f"{i}|{key}_suelto", f"SUELTA {nombre.split(' (')[0].lower()}  (ID {i}, {c}/{ciclos})", SECS, 1)]
    return st


async def ids_sweep(addr, ids):
    """Filtra de a un ID (para no saturar el clon) y guarda sus tramas etiquetadas pisado/suelto."""
    client, elm = await connect(addr)
    S["steps"] = ids_steps(ids)
    S["status"] = "listo: pulsa INICIAR"
    S["t0"] = time.time()
    for cmd in ("ATSP6", "ATS1", "ATH1", "ATCAF0", "ATSH7F0", "ATST19"):
        await elm.cmd(cmd, 2)
    f = wr = None
    cur = None
    total = {}
    try:
        while not S["stop"]:
            now = time.time()
            st = current_step(now)
            fase = st[1] if st else ""
            cid = fase.split("|")[0] if "|" in fase else None
            if cid and cid != cur:
                cur = cid
                r = await elm.cmd(f"ATCRA{cid}", 2)
                if "OK" not in r:
                    await elm.cmd("ATCM7FF", 2)
                    await elm.cmd(f"ATCF{cid}", 2)
            if cid:
                r = await elm.cmd("22F190", 1.0)
                tn = time.time()
                got = [l for l in r.split("\n") if l.split()[:1] == [cid]]
                if S["seq_start"] and got:
                    if wr is None:
                        S["csv"] = f"canids-{datetime.now():%Y%m%d-%H%M%S}.csv"
                        f = open(HERE / S["csv"], "w", newline="", encoding="utf-8")
                        wr = csv.writer(f)
                        wr.writerow(["t_s", "id", "estado", "trama"])
                    for l in got:
                        wr.writerow([round(tn - S["t0"], 3), cid, fase.split("|")[1], l])
                    f.flush()
                total[cid] = total.get(cid, 0) + len(got)
                S["status"] = f"ID {cid}: {len(got)} tramas en la ultima lectura · totales {total}"
                S["samples"].append({"t": round(tn - S["t0"], 2), "fase": fase, "rpm": None, "pedal_d": None,
                                     "pedal_e": None, "carga": None, "vel": None, "volt": None, "extra": ""})
            else:
                await asyncio.sleep(0.1)
            if S["seq_start"] and st is None and S["dtc"] is None and wr is not None:
                S["dtc"] = {"almacenados": [f"{k}: {v} tramas" for k, v in total.items()], "pendientes": []}
                S["status"] = "secuencia terminada"
    finally:
        if f:
            f.close()
        await client.disconnect()


class H(BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def _json(self, o):
        b = json.dumps(o).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(b)

    def do_GET(self):
        if self.path.startswith("/data"):
            since = int(re.search(r"since=(\d+)", self.path).group(1)) if "since=" in self.path else 0
            st = current_step(time.time())
            with LOCK:
                new = S["samples"][since:]
                n = len(S["samples"])
            self._json({"n": n, "new": new, "status": S["status"], "dtc": S["dtc"], "csv": S["csv"],
                        "step": None if st is None else {"i": st[0], "fase": st[1], "txt": st[2], "dur": st[3],
                                                         "left": st[4], "tono": st[5], "total": len(S["steps"])},
                        "running": S["seq_start"] is not None and st is not None})
        else:
            b = (HERE / "index.html").read_bytes()
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.end_headers()
            self.wfile.write(b)

    def do_POST(self):
        if self.path == "/start":
            S["seq_start"] = time.time() + 5
            S["dtc"] = None
            S["status"] = "secuencia en curso"
        self._json({"ok": True})


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--addr")
    ap.add_argument("--port", type=int, default=8765)
    ap.add_argument("--ids", help="barrido guiado por IDs CAN (lista separada por comas o 'auto')")
    ap.add_argument("--sniff", action="store_true", help="escucha pasiva del bus CAN (ATMA) en vez de PIDs")
    a = ap.parse_args()
    srv = ThreadingHTTPServer(("127.0.0.1", a.port), H)
    threading.Thread(target=srv.serve_forever, daemon=True).start()
    print(f"Panel en http://127.0.0.1:{a.port}  (Ctrl+C para salir)")
    try:
        if a.ids:
            ids = DEFAULT_IDS if a.ids == "auto" else a.ids.upper().split(",")
            asyncio.run(ids_sweep(a.addr, ids))
        else:
            asyncio.run((sniff if a.sniff else acquire)(a.addr))
    except KeyboardInterrupt:
        pass


if __name__ == "__main__":
    main()
