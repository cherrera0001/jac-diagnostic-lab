#!/usr/bin/env python3
"""Herramienta de PC (solo lectura) para ELM327 BLE, p. ej. GODIAG GT327 / OBDBLE.

Subcomandos:
  scan                      busca adaptadores BLE cercanos
  probe  [--addr MAC]       identifica adaptador, VIN, DTC (03/07/0A), cuadro congelado (02) y PIDs clave
  log    [--addr MAC] [--seconds N] [--out archivo.csv]   registra PIDs a CSV

Captura de lectura: todos los PIDs/servicios de lectura (01,02,03,06,07,09,0A) y AT. Bloquea 04 (borrar DTC), 08 y UDS.

Uso (Windows): C:\\Users\\herre\\AppData\\Local\\jac-pc-venv\\Scripts\\python.exe pc_obd.py probe
"""
import argparse
import asyncio
import csv
import re
import sys
import time
from datetime import datetime

from bleak import BleakClient, BleakScanner

WRITE_PREF = ("fff2", "ffe1")
NOTIFY_PREF = ("fff1", "ffe1")
REJECTED = {"2a00", "2a01", "2a04", "2a05", "2a07", "2a19", "2a24", "2a25", "2a26", "2a27", "2a28", "2a29"}

# Captura de solo lectura sin lista blanca de PIDs: todo lo que el coche soporte.
# Unico bloqueo: servicios que borran/escriben (04 borra DTC y destruye el cuadro congelado; 08, 10-3E, ATPP).
OBD_READ_RE = re.compile(r"^(01([0-9A-F]{2}){1,6}|(02|09)[0-9A-F]{2}([0-9A-F]{2})?|06[0-9A-F]{2}|22[0-9A-F]{4}|03|07|0A)$")


def check_allowed(cmd: str) -> None:
    c = cmd.strip().upper()
    if ";" in c or "\n" in c or "\r" in c:
        raise ValueError(f"comando compuesto bloqueado: {cmd!r}")
    if c.startswith("AT"):
        if c.startswith("ATPP"):
            raise ValueError(f"ATPP (escribe en el adaptador) bloqueado: {cmd!r}")
        return
    if not OBD_READ_RE.match(c):
        raise ValueError(f"servicio que escribe/borra bloqueado: {cmd!r}")


def short(u: str) -> str:
    u = u.lower()
    return u[4:8] if len(u) == 36 and u.startswith("0000") else u


class Elm:
    def __init__(self, client: BleakClient, w, n):
        self.c, self.w, self.n = client, w, n
        self.buf = ""
        self.ev = asyncio.Event()

    def _on(self, _h, data: bytearray):
        self.buf += data.decode("ascii", "ignore")
        if ">" in self.buf:
            self.ev.set()

    async def start(self):
        await self.c.start_notify(self.n, self._on)

    async def cmd(self, cmd: str, timeout: float = 6.0) -> str:
        check_allowed(cmd)
        self.buf = ""
        self.ev.clear()
        await self.c.write_gatt_char(self.w, (cmd.strip() + "\r").encode(), response=False)
        try:
            await asyncio.wait_for(self.ev.wait(), timeout)
        except asyncio.TimeoutError:
            pass
        txt = self.buf.replace(">", "").replace("\r", "\n")
        lines = [l.strip() for l in txt.split("\n") if l.strip() and l.strip().upper() != cmd.strip().upper() and "SEARCHING" not in l.upper()]
        return "\n".join(lines)

    async def init(self):
        for c in ("ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATAT1", "ATSP0"):
            await self.cmd(c, 4 if c == "ATZ" else 2)
            if c == "ATZ":
                await asyncio.sleep(1)


def pick_chars(client: BleakClient):
    w = n = None
    for s in client.services:
        for ch in s.characteristics:
            sid = short(ch.uuid)
            if sid in REJECTED:
                continue
            p = ch.properties
            if sid in WRITE_PREF and ("write" in p or "write-without-response" in p):
                w = w or ch.uuid
            if sid in NOTIFY_PREF and ("notify" in p or "indicate" in p):
                n = n or ch.uuid
    if not (w and n):
        raise RuntimeError("no encontré FFF1/FFF2 ni FFE1; ¿es un adaptador BLE ELM327?")
    return w, n


async def find_addr(addr):
    if addr:
        return addr
    print("Buscando adaptador BLE...")
    found = await BleakScanner.discover(timeout=8, return_adv=True)
    for a, (dev, adv) in found.items():
        name = (dev.name or adv.local_name or "").upper()
        uu = [short(u) for u in adv.service_uuids]
        if any(k in name for k in ("OBD", "ELM", "VGATE", "GT327", "GODIAG")) or "fff0" in uu or "ffe0" in uu:
            print(f"  usando {a} ({dev.name or adv.local_name})")
            return a
    sys.exit("No se encontró ningún adaptador OBD BLE. Enciende el contacto y acércalo.")


async def connect(addr):
    addr = await find_addr(addr)
    client = BleakClient(addr)
    await client.connect()
    w, n = pick_chars(client)
    elm = Elm(client, w, n)
    await elm.start()
    await elm.init()
    return client, elm


# ---------- decodificadores ----------
def hexbytes(resp: str, prefix: str):
    """Une líneas de respuesta y devuelve bytes tras el prefijo (ej. '410C')."""
    out = []
    for l in resp.split("\n"):
        h = re.sub(r"[^0-9A-Fa-f]", "", l).upper()
        if prefix in h:
            out.append(h[h.index(prefix) + len(prefix):])
    if not out:
        return None
    h = out[0]
    return [int(h[i:i + 2], 16) for i in range(0, len(h) - 1, 2)]


PIDS = {
    "0104": ("carga_motor_%", 1, lambda b: b[0] * 100 / 255),
    "0105": ("refrigerante_C", 1, lambda b: b[0] - 40),
    "010B": ("MAP_kPa", 1, lambda b: b[0]),
    "010C": ("RPM", 2, lambda b: (b[0] * 256 + b[1]) / 4),
    "010D": ("velocidad_kmh", 1, lambda b: b[0]),
    "010F": ("aire_admision_C", 1, lambda b: b[0] - 40),
    "0110": ("MAF_gs", 2, lambda b: (b[0] * 256 + b[1]) / 100),
    "0111": ("acelerador_%", 1, lambda b: b[0] * 100 / 255),
    "0123": ("presion_riel_kPa", 2, lambda b: (b[0] * 256 + b[1]) * 10),
    "0142": ("voltaje_modulo_V", 2, lambda b: (b[0] * 256 + b[1]) / 1000),
    "015C": ("aceite_C", 1, lambda b: b[0] - 40),
    "0145": ("acelerador_rel_%", 1, lambda b: b[0] * 100 / 255),
    "0149": ("pedal_D_%", 1, lambda b: b[0] * 100 / 255),
    "014A": ("pedal_E_%", 1, lambda b: b[0] * 100 / 255),
}


async def read_pid(elm: Elm, pid: str):
    name, n, fn = PIDS[pid]
    r = await elm.cmd(pid, 3)
    b = hexbytes(r, "41" + pid[2:])
    if not b or len(b) < n:
        return None
    return round(fn(b), 2)


def decode_dtc(resp: str, svc: str):
    """Decodifica 03/07/0A. En CAN el primer byte tras el servicio es el conteo."""
    codes = []
    for l in resp.split("\n"):
        h = re.sub(r"[^0-9A-F]", "", l.upper())
        if not h.startswith(svc):
            continue
        h = h[2:]
        if svc == "42":  # cuadro congelado: PID 02 + n.º de cuadro, luego el DTC
            h = h[4:]
        elif len(h) % 4 == 2:  # byte de conteo (CAN)
            h = h[2:]
        for i in range(0, len(h) - 3, 4):
            v = int(h[i:i + 4], 16)
            if v:
                codes.append(f"{'PCBU'[v >> 14]}{(v >> 12) & 3}{(v >> 8) & 15:X}{v & 255:02X}")
    return codes


def decode_vin(resp: str) -> str:
    """Une las tramas ISO-TP '0:'/'1:'/'2:' de 0902 y devuelve el VIN en ASCII."""
    h = ""
    for l in resp.split("\n"):
        m = re.match(r"^\d:(.*)$", l.strip())
        if m:
            h += re.sub(r"[^0-9A-F]", "", m.group(1).upper())
    h = h[h.find("4902") + 6:] if "4902" in h else h
    return bytes(int(h[i:i + 2], 16) for i in range(0, len(h) - 1, 2)).decode("ascii", "ignore")


# ---------- subcomandos ----------
async def do_scan(_a):
    d = await BleakScanner.discover(timeout=10, return_adv=True)
    for a, (dev, adv) in sorted(d.items(), key=lambda x: -x[1][1].rssi):
        print(f"{a}  rssi={adv.rssi:4}  {dev.name or adv.local_name or '-'}  {[short(u) for u in adv.service_uuids][:3]}")


async def do_probe(a):
    client, elm = await connect(a.addr)
    try:
        print("ATI :", await elm.cmd("ATI"))
        print("ATRV:", await elm.cmd("ATRV"), "(voltaje que ve el adaptador)")
        print("Protocolo:", await elm.cmd("ATDPN"))
        sup = await elm.cmd("0100", 10)
        print("PIDs 00-20:", sup)
        vin = await elm.cmd("0902", 8)
        print("VIN:", decode_vin(vin) or vin.replace("\n", " | "))
        for svc, nm in (("03", "almacenados"), ("07", "pendientes"), ("0A", "permanentes")):
            r = await elm.cmd(svc, 8)
            resp = {"03": "43", "07": "47", "0A": "4A"}[svc]
            print(f"DTC {nm}: {decode_dtc(r, resp) or 'ninguno'}   [{r.replace(chr(10), ' | ')}]")
        ff = await elm.cmd("020200", 5)
        print("Cuadro congelado (DTC que lo causó):", decode_dtc(ff, "42") or ff.replace("\n", " | "))
        print("PIDs en vivo:")
        for pid in PIDS:
            v = await read_pid(elm, pid)
            print(f"  {PIDS[pid][0]:20} {'sin dato' if v is None else v}")
    finally:
        await client.disconnect()


async def do_log(a):
    client, elm = await connect(a.addr)
    out = a.out or f"captura-{datetime.now():%Y%m%d-%H%M%S}.csv"
    t0 = time.time()
    try:
        with open(out, "w", newline="", encoding="utf-8") as f:
            wr = csv.writer(f)
            wr.writerow(["t_s"] + [PIDS[p][0] for p in PIDS])
            while time.time() - t0 < a.seconds:
                row = [round(time.time() - t0, 2)]
                for pid in PIDS:
                    row.append(await read_pid(elm, pid))
                wr.writerow(row)
                f.flush()
                print(row)
    except KeyboardInterrupt:
        pass
    finally:
        await client.disconnect()
    print("Guardado:", out)


# Pasos de la captura guiada: (fase, instruccion, segundos)
GUIDED_STEPS = (
    [("1_ralenti", "NO TOQUES NADA: ralenti quieto", 20)]
    + [x for i in range(1, 6) for x in (
        (f"2_freno{i}_pisar", f"PISA el freno a fondo y mantenlo ({i}/5)", 4),
        (f"2_freno{i}_soltar", f"SUELTA el freno ({i}/5)", 4))]
    + [x for i in range(1, 4) for x in (
        (f"3_acel{i}_subir", f"ACELERA suave hasta ~2000 rpm y mantenlo ({i}/3)", 5),
        (f"3_acel{i}_soltar", f"SUELTA el acelerador ({i}/3)", 5))]
    + [("4_ralenti_final", "NO TOQUES NADA: ralenti quieto", 15)]
)
GUIDED_PIDS = ["010C", "010D", "0104", "0142", "0145", "0149", "014A", "0111"]


def beep():
    try:
        import winsound
        winsound.Beep(1000, 250)
    except Exception:
        print("\a", end="", flush=True)


async def supported_pids(elm: Elm):
    sup = set()
    for base in (0x00, 0x20, 0x40):
        b = hexbytes(await elm.cmd(f"01{base:02X}", 8), f"41{base:02X}")
        if not b or len(b) < 4:
            break
        mask = int.from_bytes(bytes(b[:4]), "big")
        for i in range(32):
            if mask & (1 << (31 - i)):
                sup.add(f"01{base + i + 1:02X}")
        if not mask & 1:
            break
    return sup


async def do_guided(a):
    client, elm = await connect(a.addr)
    out = a.out or f"captura-guiada-{datetime.now():%Y%m%d-%H%M%S}.csv"
    scale = a.scale
    try:
        sup = await supported_pids(elm)
        pids = [p for p in GUIDED_PIDS if p in sup] or GUIDED_PIDS
        print("PIDs usados:", ", ".join(f"{p}={PIDS[p][0]}" for p in pids))
        print("\nCONDICIONES: vehiculo DETENIDO, freno de mano puesto, punto muerto, nadie delante.")
        print("Empieza en 5 s. Ctrl+C aborta (se guarda lo capturado).\n")
        await asyncio.sleep(5)
        t0 = time.time()
        rows = []
        with open(out, "w", newline="", encoding="utf-8") as f:
            wr = csv.writer(f)
            wr.writerow(["t_s", "fase"] + [PIDS[p][0] for p in pids])
            for fase, texto, dur in GUIDED_STEPS:
                dur = max(2, int(dur * scale))
                beep()
                print(f"\n>>> {texto}  ({dur} s)")
                t_end = time.time() + dur
                while time.time() < t_end:
                    row = [round(time.time() - t0, 2), fase]
                    for pid in pids:
                        row.append(await read_pid(elm, pid))
                    wr.writerow(row); f.flush(); rows.append(row)
                    print(f"   {int(t_end - time.time()):2d}s  " + "  ".join(
                        f"{PIDS[p][0].split('_')[0]}={v}" for p, v in zip(pids, row[2:])), end="\r")
        print("\n\nCaptura terminada. Releyendo DTC...")
        for svc, resp in (("03", "43"), ("07", "47")):
            print(f"  DTC {svc}:", decode_dtc(await elm.cmd(svc, 8), resp) or "ninguno")
        print(f"\nResumen por fase (min..max):")
        names = [PIDS[p][0] for p in pids]
        for fase in dict.fromkeys(r[1] for r in rows):
            sub = [r for r in rows if r[1] == fase]
            cols = []
            for j, nm in enumerate(names):
                v = [r[2 + j] for r in sub if r[2 + j] is not None]
                if v and nm.split("_")[0] in ("RPM", "pedal", "acelerador", "voltaje", "velocidad", "carga"):
                    cols.append(f"{nm.split('_')[0]}{nm.split('_')[1] if nm.startswith('pedal') else ''}={min(v)}..{max(v)}")
            print(f"  {fase:18} " + "  ".join(cols))
        print("\nGuardado:", out)
    except KeyboardInterrupt:
        print("\nAbortado.")
    finally:
        await client.disconnect()


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = p.add_subparsers(dest="c", required=True)
    sub.add_parser("scan").set_defaults(f=do_scan)
    pr = sub.add_parser("probe"); pr.add_argument("--addr"); pr.set_defaults(f=do_probe)
    lg = sub.add_parser("log"); lg.add_argument("--addr"); lg.add_argument("--seconds", type=int, default=60)
    lg.add_argument("--out"); lg.set_defaults(f=do_log)
    gd = sub.add_parser("guided", help="captura interactiva: te indica cuando frenar/acelerar (vehiculo detenido)")
    gd.add_argument("--addr"); gd.add_argument("--out")
    gd.add_argument("--scale", type=float, default=1.0, help="factor de duracion de cada paso (0.3 = prueba rapida)")
    gd.set_defaults(f=do_guided)
    a = p.parse_args()
    asyncio.run(a.f(a))


if __name__ == "__main__":
    main()
