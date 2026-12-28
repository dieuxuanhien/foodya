import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { getSettlement, listSettlements } from '../api/settlements';
import { EmptyState, LoadingCenter, Pagination, formatCurrency, formatDate } from './ui';

export default function SettlementHistory() {
  const [type, setType] = useState('');
  const [page, setPage] = useState(0);
  const [id, select] = useState('');
  const history = useQuery({
    queryKey: ['admin-wallets', 'history', type, page],
    queryFn: () => listSettlements(page, type || undefined),
  });
  const detail = useQuery({
    queryKey: ['admin-wallets', 'settlement', id],
    queryFn: () => getSettlement(id),
    enabled: !!id,
  });
  const rows = history.data?.data.data ?? [];
  const meta = history.data?.data.meta;
  const item = detail.data?.data.data;
  return (
    <>
      <div className="toolbar">
        <select
          className="select"
          aria-label="Payee type"
          value={type}
          onChange={(e) => {
            setType(e.target.value);
            setPage(0);
          }}
        >
          <option value="">All payees</option>
          <option value="MERCHANT">Merchants</option>
          <option value="DRIVER">Drivers</option>
        </select>
        <span className="text-muted">Read-only history from before wallet withdrawals.</span>
      </div>
      {history.isLoading ? (
        <LoadingCenter />
      ) : history.isError ? (
        <EmptyState title="Could not load settlements" />
      ) : !rows.length ? (
        <EmptyState title="No historical settlements" />
      ) : (
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Settled</th>
                <th>Payee</th>
                <th>Role</th>
                <th>Direction</th>
                <th>Orders</th>
                <th>Net</th>
                <th>Action</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((row) => (
                <tr key={row.settlementId}>
                  <td>{formatDate(row.settledAt)}</td>
                  <td>{row.payeeName}</td>
                  <td>{row.payeeType}</td>
                  <td>{row.direction}</td>
                  <td>{row.orderCount}</td>
                  <td>{formatCurrency(row.netAmount)}</td>
                  <td>
                    <button className="btn btn-ghost btn-sm" onClick={() => select(row.settlementId)}>
                      Details
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {meta && <Pagination {...meta} onPage={setPage} />}
      {id && (
        <div className="modal-backdrop" onClick={() => select('')}>
          <div className="modal wide-modal" onClick={(e) => e.stopPropagation()}>
            <h2 className="modal-title">Settlement {id}</h2>
            {detail.isLoading ? (
              <LoadingCenter />
            ) : !item ? (
              <EmptyState title="Could not load settlement" />
            ) : (
              <>
                <p>
                  {item.settlement.payeeName} · {item.settlement.payeeUserId}
                </p>
                <p>
                  Recorded by {item.settlement.settledBy} · {formatDate(item.settlement.settledAt)}
                </p>
                <p>{item.settlement.note}</p>
                <div className="table-wrap">
                  <table>
                    <thead>
                      <tr>
                        <th>Order</th>
                        <th>Gross</th>
                        <th>Platform fee</th>
                        <th>Cash collected</th>
                        <th>Net</th>
                      </tr>
                    </thead>
                    <tbody>
                      {item.lines.map((line) => (
                        <tr key={line.orderId}>
                          <td>{line.orderCode}</td>
                          <td>{formatCurrency(line.grossAmount)}</td>
                          <td>{formatCurrency(line.platformFeeAmount)}</td>
                          <td>{formatCurrency(line.cashCollectedAmount)}</td>
                          <td>{formatCurrency(line.netAmount)}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </>
            )}
            <div className="modal-footer">
              <button className="btn btn-primary" onClick={() => select('')}>
                Close
              </button>
            </div>
          </div>
        </div>
      )}
    </>
  );
}
