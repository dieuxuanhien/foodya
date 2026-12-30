"""Set up only SePay sandbox IPN, demo accounts and the two-sided payout simulation."""
from pathlib import Path
import os
import runpy
import secrets
import uuid

setup = runpy.run_path(str(Path(__file__).with_name("setup-sepay.py")))
sepay, env = setup["sepay"], setup["CONFIG"]
host = 'https://foodyahook.xuanhien.io.vn'
ipn = host + '/api/v1/payments/sepay/ipn'
callback = host + '/api/v1/payouts/sepay/callback'
# Label, mock holder name, initial amount in VND.
accounts = [
    ('Platform', 'FOODYA PLATFORM', 50000000), ('Driver', 'NGUYEN VAN A', 500000),
    ('Merchant', 'PHO HA NOI', 5000000), ('Customer', 'ALICE', 2000000),
    ('DriverB', 'TRAN VAN B', 300000), ('MerchantB', 'COM TAM', 3000000),
]


def main():
    os.umask(0o077)
    if env.is_symlink() or not env.is_file():
        raise SystemExit('Set up the ACB sandbox account first.')
    cfg = dict(x.split('=', 1) for x in env.read_text().splitlines() if x.startswith('FOODYA_') and '=' in x)
    def setting(name, value):
        if name not in cfg:
            with env.open('a') as f:
                os.fchmod(f.fileno(), 0o600)
                f.write(f'\n{name}={value}\n')
            cfg[name] = value
        return cfg[name]
    current = sepay('pg', 'ipn', 'get')
    if current['configured'] and not current['ipn_url'].startswith(host + '/'):
        raise SystemExit('Existing sandbox IPN belongs to a different domain.')
    key = setting('FOODYA_SEPAY_IPN_SECRET', secrets.token_hex(24))
    sepay('pg', 'ipn', 'set', ipn, '--active', '--content-type', 'application/json',
          '--auth-type', 'SECRET_KEY', '--secret', '-', secret=key)
    state = sepay('pg', 'ipn', 'get')
    assert state['active'] and state['ipn_url'] == ipn and state['auth_type'] == 'SECRET_KEY'
    print('IPN active, SECRET_KEY', ipn, flush=True)
    banks = sepay('bank-account', 'list')
    selected = []
    for label, holder, amount in accounts:
        name = 'Foodya ' + label
        matches = [b for b in banks if b['label'] == name]
        if not matches:
            matches = [sepay('bank-account','create','--bank','TPB','--account-type',
                             'enterprise' if label in ('Platform','Merchant','MerchantB') else 'individual',
                             '--holder-name',holder,'--label',name)]
        if len(matches) != 1 or matches[0]['bank_code'] != 'TPB' or not matches[0]['active']:
            raise SystemExit('Check the TPBank sandbox account ' + name)
        bank = matches[0]
        selected.append(bank)
        account_id = bank['id']
        if setting('FOODYA_SEPAY_TPB_' + label.upper(), account_id) != account_id:
            raise SystemExit('Sandbox account changed: ' + name)
        ref = 'FOODYASEED' + label.upper()
        if not sepay('transaction','list','--bank-account',account_id,'--search',ref):
            sepay('sandbox','simulate','payment_in','--bank-account',account_id,'--amount',str(amount),
                  '--override','content=' + ref,'--idempotency-key',str(uuid.uuid5(uuid.NAMESPACE_URL,account_id+ref)))
        print(name,'ready',flush=True)
    hooks = [h for h in sepay('webhook','list') if h['webhook_url']==callback or h['name']=='Foodya Payouts']
    if not hooks:
        secret = setting('FOODYA_SEPAY_PAYOUT_SECRET', secrets.token_hex(24))
        args = []
        for bank in selected:
            args += ['--bank-account',bank['id'],'--bank-config',bank['id']+'=on:none']
        sepay('webhook','create','--name','Foodya Payouts','--url',callback,'--auth-type','hmac',
              '--secret','-','--event-type','all','--content-type','json','--bank-mode','multi',*args,secret=secret)
        hooks = [h for h in sepay('webhook','list') if h['name']=='Foodya Payouts']
    assert len(hooks)==1 and cfg.get('FOODYA_SEPAY_PAYOUT_SECRET')
    hook = sepay('webhook','get',hooks[0]['id'])
    assert hook['active'] and hook['webhook_url']==callback and hook['authen_type']=='HMAC_SHA256'
    assert set(hook['bank_config'])=={b['id'] for b in selected}
    setting('FOODYA_PAYOUT_MODE','SEMI_AUTO')
    setting('FOODYA_PAYOUT_AUTO_LIMIT','500000')
    setting('FOODYA_PAYOUT_INTERVAL_MS','15000')
    setting('FOODYA_PAYOUT_MAX_RETRIES','3')
    print('Payout webhook active',callback)


if __name__ == '__main__':
    main()
