#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
command -v sepay >/dev/null
if ! grep -qs '^FOODYA_SEPAY_BANK_ID=.' .env; then
  python3 scripts/setup-sepay.py
fi
if ! grep -qs '^FOODYA_SEPAY_PAYOUT_SECRET=.' .env; then
  python3 scripts/setup-sepay-checkout.py
fi
if [[ -z "${JAVA_HOME:-}" && -x /usr/lib/jvm/java-21-openjdk/bin/java ]]; then
  export JAVA_HOME=/usr/lib/jvm/java-21-openjdk
fi
exec mvn spring-boot:test-run -Dspring-boot.run.main-class=demo.SePayDemo "$@"
