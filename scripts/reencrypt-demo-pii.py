#!/usr/bin/env python3
"""部署前置步骤：把演示种子 PII 密文重加密为当前环境密钥，并重算手机号盲索引。

演示种子 `db/demo/demo_seed.sql` 使用仓库内的 demo 密钥生成 `v1:` 密文与 `mobile_hash`；
当目标环境使用独立的 `PII_AES_GCM_MASTER_KEY` / `MOBILE_HMAC_SALT` 时，种子密文无法解密。
本脚本幂等执行：

1. 能用当前 `PII_AES_GCM_MASTER_KEY` 解密的行直接跳过；
2. 否则尝试用 demo 密钥解密，成功后用当前密钥重新加密，并用当前 `MOBILE_HMAC_SALT`
   重算 `mobile_hash`；
3. 两种密钥都无法解密的行视为失败，脚本返回非零退出码阻止发布。

环境变量：
- `ENV_FILE`：部署环境文件路径（默认 `deploy/prod/single-node/.env`）
- `MYSQL_CONTAINER`：MySQL 容器名或 ID（缺省按 compose 项目名自动查找）
- `COMPOSE_FILE`：compose 文件路径（默认 `deploy/prod/single-node/docker-compose.yml`）
"""
import base64
import hashlib
import hmac
import os
import re
import subprocess
import sys

from cryptography.hazmat.primitives.ciphers.aead import AESGCM

ROOT_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ENV_FILE = os.environ.get('ENV_FILE') or os.path.join(ROOT_DIR, 'deploy/prod/single-node/.env')
COMPOSE_FILE = os.environ.get('COMPOSE_FILE') or os.path.join(
    ROOT_DIR, 'deploy/prod/single-node/docker-compose.yml')

DEMO_MASTER_KEY = 'replace_with_base64_encoded_32_byte_key'
DEMO_HMAC_SALT = 'replace_with_random_hmac_salt'

TARGETS = [
    ('tnt_tenant', 'contact_phone_encrypted', None),
    ('dst_distributor', 'mobile_encrypted', 'mobile_hash'),
    ('tnt_user', 'mobile_encrypted', 'mobile_hash'),
    ('stl_withdrawal_request', 'payee_info_encrypted', None),
    ('int_channel_config', 'secret_encrypted', None),
]


def load_env(path):
    values = {}
    with open(path, 'r', encoding='utf-8') as handle:
        for line in handle:
            line = line.strip()
            if not line or line.startswith('#') or '=' not in line:
                continue
            key, value = line.split('=', 1)
            values[key.strip()] = value.strip()
    return values


def resolve_mysql_container():
    explicit = os.environ.get('MYSQL_CONTAINER')
    if explicit:
        return explicit
    project = 'dms-prod-single-node'
    try:
        with open(COMPOSE_FILE, 'r', encoding='utf-8') as handle:
            for line in handle:
                match = re.match(r'^name:\s*(\S+)\s*$', line)
                if match:
                    project = match.group(1)
                    break
    except OSError:
        pass
    result = subprocess.run(
        ['docker', 'ps', '-q',
         '--filter', f'label=com.docker.compose.project={project}',
         '--filter', 'label=com.docker.compose.service=mysql'],
        capture_output=True, text=True,
    )
    container = result.stdout.strip().splitlines()
    if not container:
        raise RuntimeError(f'MySQL container not found for compose project {project}')
    return container[0]


MYSQL_CONTAINER = resolve_mysql_container()


def mysql_query(sql):
    result = subprocess.run(
        ['docker', 'exec', '-i', MYSQL_CONTAINER, 'sh', '-c',
         'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot -N -B --raw "$MYSQL_DATABASE"'],
        input=sql, text=True, capture_output=True,
    )
    if result.returncode != 0:
        raise RuntimeError(result.stderr.strip())
    return [line.split('\t') for line in result.stdout.splitlines() if line != '']


def mysql_exec(sql):
    result = subprocess.run(
        ['docker', 'exec', '-i', MYSQL_CONTAINER, 'sh', '-c',
         'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot "$MYSQL_DATABASE"'],
        input=sql, text=True, capture_output=True,
    )
    if result.returncode != 0:
        raise RuntimeError(result.stderr.strip())


def sql_str(value):
    return "'" + value.replace('\\', '\\\\').replace("'", "\\'") + "'"


env = load_env(ENV_FILE)
prod_master = env.get('PII_AES_GCM_MASTER_KEY')
prod_salt = env.get('MOBILE_HMAC_SALT')
if not prod_master or not prod_salt:
    raise SystemExit(f'Missing PII_AES_GCM_MASTER_KEY or MOBILE_HMAC_SALT in {ENV_FILE}')

prod_aes = AESGCM(hashlib.sha256(prod_master.encode()).digest())
demo_aes = AESGCM(hashlib.sha256(DEMO_MASTER_KEY.encode()).digest())
prod_hmac_key = hashlib.sha256(prod_salt.encode()).digest()


def decrypt(aes, text):
    if not text or not text.startswith('v1:'):
        raise ValueError('bad format')
    payload = base64.b64decode(text[3:])
    return aes.decrypt(payload[:12], payload[12:], None).decode('utf-8')


def encrypt(aes, plaintext):
    iv = os.urandom(12)
    return 'v1:' + base64.b64encode(
        iv + aes.encrypt(iv, plaintext.encode('utf-8'), None)).decode('ascii')


def blind_index(plaintext):
    return hmac.new(prod_hmac_key, plaintext.encode('utf-8'), hashlib.sha256).hexdigest()


statements = []
failed_total = 0
reencrypted_total = 0

for table, column, hash_column in TARGETS:
    select_cols = f'id, {column}' + (f', {hash_column}' if hash_column else '')
    rows = mysql_query(f'SELECT {select_cols} FROM {table} WHERE {column} IS NOT NULL ORDER BY id;')
    already = 0
    reencrypted = 0
    hash_fixed = 0
    failed = []
    for row in rows:
        row_id, cipher = row[0], row[1]
        old_hash = row[2] if hash_column else None
        try:
            plain = decrypt(prod_aes, cipher)
            already += 1
            if hash_column and blind_index(plain) != old_hash:
                statements.append(
                    f'UPDATE {table} SET {hash_column}={sql_str(blind_index(plain))} WHERE id={row_id};')
                hash_fixed += 1
            continue
        except Exception:
            pass
        try:
            plain = decrypt(demo_aes, cipher)
        except Exception:
            failed.append(row_id)
            continue
        new_cipher = encrypt(prod_aes, plain)
        if hash_column:
            statements.append(
                f'UPDATE {table} SET {column}={sql_str(new_cipher)}, '
                f'{hash_column}={sql_str(blind_index(plain))} WHERE id={row_id};')
        else:
            statements.append(f'UPDATE {table} SET {column}={sql_str(new_cipher)} WHERE id={row_id};')
        reencrypted += 1
    reencrypted_total += reencrypted
    failed_total += len(failed)
    print(f'{table}.{column}: total={len(rows)} already={already} reencrypted={reencrypted} '
          f'hash_fixed={hash_fixed} failed={len(failed)}')
    if failed:
        print(f'  failed ids: {",".join(failed)}')

if statements:
    mysql_exec('START TRANSACTION;\n' + '\n'.join(statements) + '\nCOMMIT;\n')

verify_failed = 0
hash_mismatch = 0
for table, column, hash_column in TARGETS:
    select_cols = f'id, {column}' + (f', {hash_column}' if hash_column else '')
    rows = mysql_query(f'SELECT {select_cols} FROM {table} WHERE {column} IS NOT NULL ORDER BY id;')
    for row in rows:
        try:
            plain = decrypt(prod_aes, row[1])
        except Exception:
            verify_failed += 1
            continue
        if hash_column and blind_index(plain) != row[2]:
            hash_mismatch += 1

print(f'demo PII re-encryption done: reencrypted={reencrypted_total} failed={failed_total} '
      f'verify_failed={verify_failed} hash_mismatch={hash_mismatch}')
if failed_total or verify_failed or hash_mismatch:
    sys.exit(1)
