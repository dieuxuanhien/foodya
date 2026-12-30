import { useState } from 'react';
import { isAxiosError } from 'axios';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  beginWithdrawalTransfer,
  submitSePayPayout,
  getWalletAccounts,
  getWalletTransactions,
  getWithdrawals,
  payWithdrawal,
  rejectWithdrawal,
  type WalletAccount,
  type WalletTransaction,
  type WithdrawalRequest,
} from '../api/wallets';
import { EmptyState, LoadingCenter, PageHeader, StatusBadge, formatCurrency, formatDate } from '../components/ui';
import { emptyRecord, receiptFields, reviewBankRecord, type BankRecord } from './withdrawalReview';
import SettlementHistory from '../components/SettlementHistory';

const active = (row: WithdrawalRequest) => ['PENDING', 'PROCESSING'].includes(row.status);
const tabs = ['Withdrawals', 'Wallet balances', 'Settlement history'] as const;

export default function WalletsPage() {
  const client = useQueryClient();
  const [tab, setTab] = useState<(typeof tabs)[number]>('Withdrawals');
  return (
    <div className="page-content">
      <PageHeader
        title="Wallet Operations"
        subtitle="Review balances, SePay sandbox payouts and bank receipts"
        actions={
          <button
            className="btn btn-ghost"
            onClick={() => client.invalidateQueries({ queryKey: ['admin-wallets'] })}
          >
            Refresh
          </button>
        }
      />
      <div className="card">
        <div className="toolbar">
          {tabs.map((name) => (
            <button
              key={name}
              aria-pressed={tab === name}
              className={tab === name ? 'btn btn-primary' : 'btn btn-ghost'}
              onClick={() => setTab(name)}
            >
              {name}
            </button>
          ))}
        </div>
        {tab === 'Withdrawals' ? (
          <Withdrawals />
        ) : tab === 'Wallet balances' ? (
          <Balances />
        ) : (
          <SettlementHistory />
        )}
      </div>
    </div>
  );
}

function Withdrawals() {
  const [status, setStatus] = useState('ACTIVE');
  const [id, select] = useState('');
  const [search, setSearch] = useState('');
  const query = useQuery({
    queryKey: ['admin-wallets', 'requests'],
    queryFn: () => getWithdrawals(),
    refetchInterval: 5000,
  });
  const all = query.data?.data.data ?? [];
  const queue = all.filter(active);
  const rows = all.filter((row) => {
    const matches = status === 'ACTIVE' ? active(row) : !status || status === row.status;
    return (
      matches &&
      [
        row.ownerName,
        row.ownerUserId,
        row.requestId,
        row.bankTransactionId,
        row.receiptId,
        row.accountNumber,
      ].some((value) => value?.toLowerCase().includes(search.trim().toLowerCase()))
    );
  });
  const current = all.find((row) => row.requestId === id);
  return (
    <>
      <div className="toolbar">
        <select
          aria-label="Withdrawal status"
          className="select"
          value={status}
          onChange={(e) => setStatus(e.target.value)}
        >
          <option value="ACTIVE">Needs attention</option>
          <option value="">All statuses</option>
          {['PENDING', 'PROCESSING', 'PAID', 'REJECTED', 'CANCELLED'].map((s) => (
            <option key={s}>{s}</option>
          ))}
        </select>
        <input
          aria-label="Find withdrawal"
          className="input"
          placeholder="Recipient, account or reference"
          value={search}
          onChange={(e) => setSearch(e.target.value)}
        />
        {query.isSuccess && (
          <strong>
            {queue.length} open · {formatCurrency(queue.reduce((sum, r) => sum + r.amount, 0))}
          </strong>
        )}
      </div>
      {query.isLoading ? (
        <LoadingCenter />
      ) : query.isError ? (
        <EmptyState title="Unable to load withdrawals" />
      ) : !rows.length ? (
        <EmptyState title="No matching withdrawals" />
      ) : (
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Requested</th>
                <th>Recipient</th>
                <th>Role</th>
                <th>Amount</th>
                <th>Bank</th>
                <th>Status</th>
                <th>Action</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((row) => (
                <tr key={row.requestId}>
                  <td>{formatDate(row.requestedAt)}</td>
                  <td>{row.ownerName}</td>
                  <td>{row.ownerRole}</td>
                  <td>
                    <strong>{formatCurrency(row.amount)}</strong>
                  </td>
                  <td>
                    {row.bankCode} · {row.accountNumber}
                  </td>
                  <td>
                    <StatusBadge status={row.status} />
                  </td>
                  <td>
                    <button className="btn btn-ghost btn-sm" onClick={() => select(row.requestId)}>
                      {active(row) ? 'Review' : row.receiptId ? 'Receipt' : 'Details'}
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {current && <WithdrawalDialog key={id} row={current} close={() => select('')} />}
    </>
  );
}

function WithdrawalDialog({ row, close }: { row: WithdrawalRequest; close: () => void }) {
  const client = useQueryClient();
  const [action, setAction] = useState<'pay' | 'reject' | 'review'>('review');
  const [record, setRecord] = useState(emptyRecord);
  const review = reviewBankRecord(row, record);
  const [bankId, setBankId] = useState('');
  const [text, setText] = useState('');
  const [checked, setChecked] = useState(false);
  const mutation = useMutation({
    mutationFn: (op: 'begin' | 'pay' | 'reject' | 'sepay') => {
      if (op === 'sepay') return submitSePayPayout(row.requestId);
      if (op === 'begin') return beginWithdrawalTransfer(row.requestId);
      if (op === 'reject') return rejectWithdrawal(row.requestId, text.trim(), checked);
      return payWithdrawal(row.requestId, bankId.trim(), {
        bankCode: record.bankCode.trim(),
        accountName: record.accountName.trim(),
        accountNumber: record.accountNumber.trim(),
        amount: Number(record.amount),
      }, text.trim() || undefined);
    },
    onSuccess: (response) => {
      client.setQueryData<Awaited<ReturnType<typeof getWithdrawals>>>(
        ['admin-wallets', 'requests'],
        (old) =>
          old && {
            ...old,
            data: {
              ...old.data,
              data: old.data.data.map((r) => (r.requestId === row.requestId ? response.data.data : r)),
            },
          },
      );
      setAction('review');
      setBankId('');
      setRecord(emptyRecord);
      setChecked(false);
      setText('');
    },
    onSettled: () => client.invalidateQueries({ queryKey: ['admin-wallets'] }),
  });
  const busy = mutation.isPending;
  const processing = row.status === 'PROCESSING';
  const paying = action === 'pay';
  const sandbox = row.bankCode === 'TPB' && row.ownerRole !== 'CUSTOMER' &&
    (row.status === 'PENDING' || (processing && row.sePayPayout));
  return (
    <div className="modal-backdrop">
      <div className="modal" role="dialog" aria-modal="true" aria-label="Withdrawal details">
        <h2 className="modal-title">
          {row.receiptId ? 'Transfer receipt' : 'Withdrawal'} · {formatCurrency(row.amount)}
        </h2>
        <StatusBadge status={row.status} />
        <dl className="operation-details">
          <dt>Request ID</dt>
          <dd>{row.requestId}</dd>
          <dt>Requested</dt>
          <dd>{formatDate(row.requestedAt)}</dd>
          <dt>Recipient</dt>
          <dd>
            {row.ownerName} · {row.ownerRole}
            <br />
            {row.ownerUserId}
          </dd>
          <dt>Bank</dt>
          <dd>
            {row.bankName} ({row.bankCode})
          </dd>
          <dt>Account name</dt>
          <dd>{row.accountName}</dd>
          <dt>Account number</dt>
          <dd>
            <strong>{row.accountNumber}</strong>
          </dd>
          {row.transferStartedBy && (
            <>
              <dt>Started by</dt>
              <dd>
                {row.transferStartedBy}
                <br />
                {formatDate(row.transferStartedAt)}
              </dd>
            </>
          )}
          {row.receiptId && (
            <>
              <dt>Receipt ID</dt>
              <dd>{row.receiptId}</dd>
              <dt>Bank transaction ID</dt>
              <dd>{row.bankTransactionId}</dd>
              <dt>Transfer recorded</dt>
              <dd>{formatDate(row.transferredAt)}</dd>
            </>
          )}
          {row.processedBy && (
            <>
              <dt>Processed by</dt>
              <dd>
                {row.processedBy}
                <br />
                {formatDate(row.processedAt)}
              </dd>
            </>
          )}
          {row.note && (
            <>
              <dt>Note</dt>
              <dd>{row.note}</dd>
            </>
          )}
          {row.rejectionReason && (
            <>
              <dt>Reason</dt>
              <dd>{row.rejectionReason}</dd>
            </>
          )}
        </dl>
        {mutation.isError && (
          <p role="alert" className="form-error">
            {(isAxiosError(mutation.error) && mutation.error.response?.data?.message) ||
              'Unable to confirm the transfer. Check its status before retrying.'}
          </p>
        )}
        {sandbox && (
          <p role="status">
            {busy ? 'Checking both SePay transactions…' : processing
              ? 'Sandbox payout reserved. Reconcile the two movements before continuing.'
              : 'SePay Sandbox simulates a debit and credit. No real money moves.'}
          </p>
        )}
        {row.status === 'PENDING' && !sandbox && (
          <p>Start processing before making a bank transfer. This locks the request against cancellation.</p>
        )}
        {processing && !row.sePayPayout && (
          <p>
            Check the bank record and coordinate with the admin who started this transfer. Only send money once.
          </p>
        )}
        {active(row) && action !== 'review' ? (
          <>
            {paying && (
              <>
                <h3>Check the bank receipt</h3>
                <p>Enter the values from the completed transfer. Use whole VND without separators.</p>
                {(Object.keys(receiptFields) as (keyof BankRecord)[]).map((field) => (
                  <label key={field} className="form-group">
                    {receiptFields[field]}
                    <input
                      className="input"
                      autoComplete="off"
                      inputMode={field === 'amount' ? 'numeric' : 'text'}
                      aria-invalid={review.mismatches.includes(receiptFields[field])}
                      value={record[field]}
                      onChange={(event) => {
                        setRecord({ ...record, [field]: event.target.value });
                        setChecked(false);
                      }}
                    />
                  </label>
                ))}
                {review.mismatches.length > 0 && (
                  <p role="alert" className="form-error">
                    Mismatch in {review.mismatches.join(', ')}. Keep this request in processing and
                    verify the bank record before taking further action. Do not transfer again.
                  </p>
                )}
                <label className="form-group">
                  Bank transaction ID
                  <input
                    className="input"
                    maxLength={120}
                    value={bankId}
                    onChange={(e) => {
                      setBankId(e.target.value);
                      setChecked(false);
                    }}
                  />
                </label>
              </>
            )}
            <label className="form-group">
              {paying ? 'Receipt note (optional)' : 'Rejection reason'}
              <textarea className="input" maxLength={500} value={text} onChange={(e) => setText(e.target.value)} />
            </label>
            <label>
              <input
                type="checkbox"
                disabled={busy || (paying && (!review.matches || !bankId.trim()))}
                checked={checked}
                onChange={(e) => setChecked(e.target.checked)}
              />{' '}
              {paying
                ? 'I verified the completed bank transfer, amount and recipient.'
                : 'No money was sent. Return the reserved amount to this wallet.'}
            </label>
            <div className="modal-footer">
              <button
                className="btn btn-ghost"
                disabled={busy}
                onClick={() => {
                  setAction('review');
                  setBankId('');
                  setRecord(emptyRecord);
                  setChecked(false);
                  setText('');
                }}
              >
                Back
              </button>
              <button
                className={paying ? 'btn btn-primary' : 'btn btn-danger'}
                disabled={busy || !checked || (paying ? !review.matches || !bankId.trim() || !processing : !text.trim())}
                onClick={() => mutation.mutate(action)}
              >
                {paying ? 'Record transfer' : 'Reject and return funds'}
              </button>
            </div>
          </>
        ) : (
          <div className="modal-footer">
            <button className="btn btn-ghost" disabled={busy} onClick={close}>
              Close
            </button>
            {sandbox && (
              <button className="btn btn-primary" disabled={busy} onClick={() => mutation.mutate('sepay')}>
                {processing ? 'Reconcile SePay' : 'Approve · SePay Sandbox'}
              </button>
            )}
            {active(row) && !row.sePayPayout && (
              <button className="btn btn-danger" disabled={busy} onClick={() => setAction('reject')}>
                Reject
              </button>
            )}
            {row.status === 'PENDING' && (
              <button className="btn btn-primary" disabled={busy} onClick={() => mutation.mutate('begin')}>
                {sandbox ? 'Manual transfer' : 'Start processing'}
              </button>
            )}
            {processing && !row.sePayPayout && (
              <button className="btn btn-primary" disabled={busy} onClick={() => setAction('pay')}>
                Already transferred
              </button>
            )}
          </div>
        )}
      </div>
    </div>
  );
}

function Balances() {
  const [role, setRole] = useState('');
  const [search, setSearch] = useState('');
  const [selected, select] = useState<WalletAccount>();
  const query = useQuery({
    queryKey: ['admin-wallets', 'accounts', role],
    queryFn: () => getWalletAccounts(role || undefined),
  });
  const rows = (query.data?.data.data ?? []).filter((r) =>
    [r.ownerName, r.ownerUserId, r.walletId].some((value) =>
      value?.toLowerCase().includes(search.trim().toLowerCase()),
    ),
  );
  return (
    <>
      <div className="toolbar">
        <select className="select" aria-label="Owner role" value={role} onChange={(e) => setRole(e.target.value)}>
          <option value="">All owners</option>
          <option value="CUSTOMER">Customers</option>
          <option value="MERCHANT">Merchants</option>
          <option value="DRIVER">Drivers</option>
        </select>
        <input
          className="input"
          placeholder="Owner or wallet ID"
          value={search}
          onChange={(e) => setSearch(e.target.value)}
        />
      </div>
      {query.isLoading ? (
        <LoadingCenter />
      ) : query.isError ? (
        <EmptyState title="Unable to load wallets" />
      ) : !rows.length ? (
        <EmptyState title="No matching wallets" />
      ) : (
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Owner</th>
                <th>Role</th>
                <th>Wallet</th>
                <th>Balance</th>
                <th>Updated</th>
                <th>Action</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((row) => (
                <tr key={row.ownerUserId + row.walletType}>
                  <td>
                    {row.ownerName}
                    <div className="text-xs text-muted">{row.ownerUserId}</div>
                  </td>
                  <td>{row.ownerRole}</td>
                  <td>{row.walletType}</td>
                  <td>
                    <strong>{formatCurrency(row.balance)}</strong>
                  </td>
                  <td>{formatDate(row.updatedAt)}</td>
                  <td>
                    <button className="btn btn-ghost btn-sm" onClick={() => select(row)}>
                      Ledger
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {selected && <Ledger account={selected} close={() => select(undefined)} />}
    </>
  );
}

function signedAmount(t: WalletTransaction) {
  const debit =
    ['COD_ADVANCE', 'WITHDRAWAL_REQUESTED'].includes(t.transactionType) ||
    (t.transactionType === 'ADVANCE_TO_MAIN' && t.walletType === 'ADVANCE') ||
    (t.transactionType === 'MAIN_TO_ADVANCE' && t.walletType === 'MAIN');
  return (debit ? '−' : '+') + formatCurrency(t.amount);
}

function Ledger({ account, close }: { account: WalletAccount; close: () => void }) {
  const query = useQuery({
    queryKey: ['admin-wallets', 'ledger', account.ownerUserId, account.walletType],
    queryFn: () => getWalletTransactions(account.ownerUserId, account.walletType),
  });
  const rows = query.data?.data.data ?? [];
  return (
    <div className="modal-backdrop" onClick={close}>
      <div className="modal wide-modal" onClick={(e) => e.stopPropagation()}>
        <h2 className="modal-title">
          {account.ownerName} · {account.walletType}
        </h2>
        <p className="text-muted">Latest 100 transactions · {account.walletId}</p>
        {query.isLoading ? (
          <LoadingCenter />
        ) : query.isError ? (
          <EmptyState title="Unable to load transactions" />
        ) : !rows.length ? (
          <EmptyState title="No transactions" />
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Date</th>
                  <th>Type</th>
                  <th>Change</th>
                  <th>Balance</th>
                  <th>References</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((t) => (
                  <tr key={t.transactionId}>
                    <td>{formatDate(t.createdAt)}</td>
                    <td title={t.description}>{t.transactionType}</td>
                    <td>{signedAmount(t)}</td>
                    <td>{formatCurrency(t.balanceAfter)}</td>
                    <td className="text-xs">
                      {t.transactionId}
                      {t.orderId && <div>Order {t.orderId}</div>}
                      {t.paymentTransactionId && <div>Payment {t.paymentTransactionId}</div>}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        <div className="modal-footer">
          <button className="btn btn-primary" onClick={close}>
            Close
          </button>
        </div>
      </div>
    </div>
  );
}
