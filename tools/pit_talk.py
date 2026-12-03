"""
Push-to-talk for F1 Pit Wall, from the PC.

Run this on the PC you play on. When you press the hotkey it sends a tiny UDP packet to the phone, and the
phone opens its microphone. Pure Python standard library, Windows only for the key polling (on other systems
use --console to trigger with the Enter key).

    python pit_talk.py 192.168.1.50            # phone's address, default key F9
    python pit_talk.py 192.168.1.50 --key F10
    python pit_talk.py 192.168.1.50 --vk 0x77  # any Windows virtual-key code

To use a wheel button, map that button to a keyboard key in your wheel software (or with a tool such as
JoyToKey) and give this script that key.
"""
import argparse
import socket
import sys
import time

KEYS = {f"F{i}": 0x6F + i for i in range(1, 13)}
KEYS.update({"PAUSE": 0x13, "SCROLL": 0x91, "INSERT": 0x2D, "HOME": 0x24, "END": 0x23})


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("phone", help="the phone's IP address (shown in the app's Setup tab)")
    ap.add_argument("--port", type=int, default=20778)
    ap.add_argument("--key", default="F9", help="F1..F12, PAUSE, SCROLL, INSERT, HOME, END")
    ap.add_argument("--vk", type=lambda s: int(s, 0), help="Windows virtual-key code, overrides --key")
    ap.add_argument("--console", action="store_true", help="press Enter in this window instead of a hotkey")
    a = ap.parse_args()

    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    send = lambda: sock.sendto(b"TALK", (a.phone, a.port))

    if a.console or sys.platform != "win32":
        print(f"Press Enter to talk to {a.phone}:{a.port} (Ctrl+C to quit)")
        while True:
            input()
            send()
            print("TALK sent")
    import ctypes
    vk = a.vk if a.vk is not None else KEYS.get(a.key.upper())
    if vk is None:
        sys.exit(f"Unknown key {a.key}")
    print(f"Hold nothing, just tap {a.key} to talk to {a.phone}:{a.port}. Ctrl+C to quit.")
    down = False
    while True:
        pressed = bool(ctypes.windll.user32.GetAsyncKeyState(vk) & 0x8000)
        if pressed and not down:
            send()
            print("TALK sent")
        down = pressed
        time.sleep(0.02)


if __name__ == "__main__":
    main()
