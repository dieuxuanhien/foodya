"""Provision the Foodya Test mode account, code and HMAC webhook. No live mode."""
import json
import os
from pathlib import Path
import secrets
import subprocess

URL = "https://foodyahook.xuanhien.io.vn/api/v1/payments/sepay/callback"
NAME = "Foodya Sandbox"
CONFIG = Path(__file__).resolve().parents[1] / ".env"
ACCOUNT = "FOODYA_SEPAY_ACCOUNT"
BANK_ID = "FOODYA_SEPAY_BANK_ID"
WEBHOOK_SECRET = "FOODYA_SEPAY_WEBHOOK_SECRET"


def read_settings():
    settings = {}
    if CONFIG.is_symlink():
        raise SystemExit("Expected a regular backend/.env file.")
    if CONFIG.exists():
        for line in CONFIG.read_text().splitlines():
            key, sep, value = line.partition("=")
            key = key.strip()
            if not sep or key not in {ACCOUNT, BANK_ID, WEBHOOK_SECRET}:
                continue
            if key in settings:
                raise SystemExit(f"Duplicate {key} in backend/.env")
            settings[key] = value.strip().strip("\"'")
    return settings


def save_settings(bank, key):
    # Append only the three demo fields. Never overwrite unrelated dotenv settings.
    if read_settings():
        raise SystemExit("Sandbox settings already exist in backend/.env")
    with CONFIG.open("a") as out:
        os.fchmod(out.fileno(), 0o600)
        out.write(f"\n# SePay Test mode\n{ACCOUNT}={bank['account_number']}\n"
                  f"{BANK_ID}={bank['id']}\n{WEBHOOK_SECRET}={key}\n")


def sepay(*args, secret=None):
    result = subprocess.run(["sepay", "--env", "sandbox", "--no-input", "--yes", "--json", *args],
                            input=secret, capture_output=True, text=True, timeout=30)
    if result.returncode:
        raise SystemExit(f"SePay sandbox command failed ({args[0]} {args[1]}). Check CLI authentication.")
    return json.loads(result.stdout)


def setup():
    os.umask(0o077)
    settings = read_settings()
    accounts = sepay("bank-account", "list")
    if not accounts:
        sepay("sandbox", "init", "--bank", "ACB", "--seed", "0")
        accounts = sepay("bank-account", "list")
    eligible = [account for account in accounts if account["bank_code"] == "ACB" and account["active"]]
    if len(eligible) != 1:
        raise SystemExit("Expected exactly one active sandbox ACB account.")
    bank = eligible[0]
    codes = sepay("paycode", "list")
    if not any(c["prefix"] == "FD" for c in codes["PayCodeStructures"]):
        sepay("paycode", "create", "FD", "--suffix-from", "8", "--suffix-to", "8",
              "--character-type", "NumberAndLetter", "--active")
        codes = sepay("paycode", "list")
    if codes["PayCode"] != "on" or not any(
        c["prefix"] == "FD" and c["suffix_from"] == c["suffix_to"] == 8
        and c["character_type"] == "NumberAndLetter" and c["is_active"] == "on"
        for c in codes["PayCodeStructures"]
    ):
        raise SystemExit("Expected an active FD + 8 alphanumeric pay code.")
    hooks = sepay("webhook", "list")
    if not any(h.get("name") == NAME or h.get("webhook_url") == URL for h in hooks):
        if settings:
            raise SystemExit("Local config already exists, verify the selected sandbox account.")
        key = secrets.token_hex(24)
        sepay("webhook", "create", "--name", NAME, "--url", URL,
              "--event-type", "in", "--bank-mode", "single", "--bank-account", bank["id"],
              "--bank-config", bank["id"]+"=on:none", "--content-type", "json",
              "--auth-type", "hmac", "--secret", "-", "--verify-payment", secret=key)
        save_settings(bank, key)
        settings = read_settings()
        hooks = sepay("webhook", "list")
    matches = [h for h in hooks if h.get("name") == NAME]
    if len(matches) != 1 or not settings:
        raise SystemExit("Check sandbox webhook name and local config. Existing settings left untouched.")
    hook = sepay("webhook", "get", matches[0]["id"])
    print("ACB sandbox ••••" + str(bank["account_number"])[-4:])
    account_id = bank["id"]
    if not (hook["webhook_url"] == URL and hook["active"] and hook["is_verify_payment"]
            and hook["bank_mode"] == "single" and hook["bank_account_xid"] == account_id
            and hook["bank_config"][account_id]["receive_primary"]
            and hook["event_type"] == "In_only" and hook["authen_type"] == "HMAC_SHA256"
            and not hook["skip_if_no_code"] and not hook["prefix_filters"]):
        raise SystemExit("Check webhook targeting, authentication and filters.")
    if (settings.get(ACCOUNT) != str(bank["account_number"])
            or not settings.get(WEBHOOK_SECRET)
            or settings.get(BANK_ID) != account_id):
        raise SystemExit("Local sandbox settings in backend/.env do not match the selected account.")
    print(NAME, URL, "active, incoming, HMAC-SHA256, payment verification")


if __name__ == "__main__":
    setup()
