#!/usr/bin/env python3
"""Verify libxposed API 102 packaging rules for built APKs.

Checks:
  * no legacy assets/xposed_init or api-82 jar in the APK;
  * no references to de.robv.android.xposed in classes*.dex;
  * no io.github.libxposed.api.* classes defined in classes*.dex (must be compileOnly);
  * META-INF/xposed/{module.prop,java_init.list,scope.list} exist and are valid;
  * every entry in java_init.list exists in the APK's dex classes.
"""
import re
import struct
import sys
import zipfile

LEGACY = b"Lde/robv/android/xposed/"
LIBXPOSED_PREFIX = "Lio/github/libxposed/api/"
PKG_RE = re.compile(r"^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$")


def uleb(buf, off):
    result = shift = 0
    while True:
        b = buf[off]
        off += 1
        result |= (b & 0x7F) << shift
        if b < 0x80:
            return result, off
        shift += 7


def dex_strings(d):
    size, off = struct.unpack_from("<II", d, 0x38)
    out = []
    for i in range(size):
        (data_off,) = struct.unpack_from("<I", d, off + 4 * i)
        _, p = uleb(d, data_off)
        end = d.index(b"\x00", p)
        out.append(d[p:end].decode("utf-8", "replace"))
    return out


def dex_defined_classes(d):
    strings = dex_strings(d)
    t_size, t_off = struct.unpack_from("<II", d, 0x40)
    types = [strings[struct.unpack_from("<I", d, t_off + 4 * i)[0]] for i in range(t_size)]
    c_size, c_off = struct.unpack_from("<II", d, 0x60)
    return {types[struct.unpack_from("<I", d, c_off + 32 * i)[0]] for i in range(c_size)}


def parse_props(text):
    props = {}
    for line in text.splitlines():
        line = line.strip()
        if line and not line.startswith("#") and "=" in line:
            k, v = line.split("=", 1)
            props[k.strip()] = v.strip()
    return props


def check(apk, target_api=102):
    errors = []
    with zipfile.ZipFile(apk) as z:
        names = z.namelist()
        for n in names:
            if n == "assets/xposed_init":
                errors.append("legacy entry present: assets/xposed_init")
            if re.search(r"api-82[^/]*\.jar$", n):
                errors.append(f"legacy jar present: {n}")

        defined = set()
        for n in sorted(x for x in names if re.fullmatch(r"classes\d*\.dex", x)):
            d = z.read(n)
            if LEGACY in d:
                errors.append(f"{n}: references de.robv.android.xposed")
            cls = dex_defined_classes(d)
            bundled = sorted(c for c in cls if c.startswith(LIBXPOSED_PREFIX))
            if bundled:
                errors.append(f"{n}: bundles libxposed API classes (must be compileOnly): {bundled[:3]}")
            defined |= cls

        def read(name):
            try:
                return z.read(name).decode("utf-8")
            except KeyError:
                errors.append(f"missing {name}")
                return None

        prop = read("META-INF/xposed/module.prop")
        if prop is not None:
            p = parse_props(prop)
            for key in ("minApiVersion", "targetApiVersion"):
                if not p.get(key, "").isdigit():
                    errors.append(f"module.prop: {key} missing or not an integer")
            if p.get("targetApiVersion", "").isdigit() and int(p["targetApiVersion"]) != target_api:
                errors.append(f"module.prop: targetApiVersion={p['targetApiVersion']}, expected {target_api}")
            if (
                p.get("minApiVersion", "").isdigit()
                and p.get("targetApiVersion", "").isdigit()
                and int(p["minApiVersion"]) > int(p["targetApiVersion"])
            ):
                errors.append("module.prop: minApiVersion > targetApiVersion")
            if "staticScope" in p and p["staticScope"] not in ("true", "false"):
                errors.append("module.prop: staticScope must be true or false")

        init = read("META-INF/xposed/java_init.list")
        if init is not None:
            entries = [l.strip() for l in init.splitlines() if l.strip() and not l.startswith("#")]
            if not entries:
                errors.append("java_init.list is empty")
            for e in entries:
                if "L" + e.replace(".", "/") + ";" not in defined:
                    errors.append(f"java_init.list: {e} is not defined in the APK's dex")

        scope = read("META-INF/xposed/scope.list")
        if scope is not None:
            pkgs = [l.strip() for l in scope.splitlines() if l.strip()]
            if not pkgs:
                errors.append("scope.list is empty")
            for s in pkgs:
                if not PKG_RE.match(s):
                    errors.append(f"scope.list: invalid package name {s!r}")
            if len(set(pkgs)) != len(pkgs):
                errors.append("scope.list: duplicate package")
    return errors


def main():
    if len(sys.argv) != 2:
        print("Usage: check_api102_apk.py <apk>")
        sys.exit(2)
    errors = check(sys.argv[1])
    for e in errors:
        print(f"ERROR: {e}")
    print(f"API102-APK-SCAN {sys.argv[1]}: {'FAIL' if errors else 'PASS'} ({len(errors)} problem(s))")
    sys.exit(1 if errors else 0)


if __name__ == "__main__":
    main()
