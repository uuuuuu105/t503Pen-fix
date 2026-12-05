#!/usr/bin/env python3
"""把模块 jar 加密成 .pmod：PENFIXM1 + 12B IV + AES-GCM(密文+tag)。
密钥 = SHA-256(本地 secret || 签名证书 SHA-256 || "v1")，与宿主 ModuleCrypto 一致。
secret 只存在 ~/.config/penfix/module_secret，不进仓库。"""
import os
import sys
from hashlib import sha256

from cryptography.hazmat.primitives.ciphers.aead import AESGCM

CERT_SHA = bytes.fromhex(
    "3c73507b9ed0b325b4b4668c871cae91fb12a1fda8857abba83c6cc4715e4366")
MAGIC = b"PENFIXM1"


def module_key():
    p = os.path.expanduser("~/.config/penfix/module_secret")
    sec = bytes.fromhex(open(p, encoding="utf-8").read().strip())
    return sha256(sec + CERT_SHA + b"v1").digest()


def encrypt(src, dst):
    data = open(src, "rb").read()
    iv = os.urandom(12)
    blob = MAGIC + iv + AESGCM(module_key()).encrypt(iv, data, None)
    open(dst, "wb").write(blob)
    return len(blob)


if __name__ == "__main__":
    if len(sys.argv) < 3:
        print("用法: encrypt_module.py <in.jar> <out.pmod>", file=sys.stderr)
        sys.exit(2)
    n = encrypt(sys.argv[1], sys.argv[2])
    print("enc ->", sys.argv[2], n, "B")
