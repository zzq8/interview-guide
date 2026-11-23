import { useState, type FormEvent } from 'react';
import { recordKbApi } from '../api/recordKb';
import { getErrorMessage } from '../api/request';
import type { RecordImportReceipt } from '../types/recordKb';

const outcomes = { IMPORTED: '导入成功', REPLAYED: '此文件已导入', REJECTED: '工作簿未通过校验' };
const button = 'btn-secondary rounded-lg px-3 py-2 disabled:opacity-50';

export default function KbExcelImport({ kbId, onImported }: { kbId: number; onImported: () => void }) {
  const [file, setFile] = useState<File | null>(null);
  const [receipt, setReceipt] = useState<RecordImportReceipt | null>(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  async function download() {
    setError('');
    setBusy(true);
    try {
      const url = URL.createObjectURL(await recordKbApi.template(kbId));
      const anchor = document.createElement('a');
      anchor.href = url;
      anchor.download = 'record-kb-template.xlsx';
      anchor.click();
      setTimeout(() => URL.revokeObjectURL(url), 1000);
    } catch (err) {
      setError(getErrorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (!file || busy) return;
    setReceipt(null);
    setError('');
    setBusy(true);
    try {
      const result = await recordKbApi.importWorkbook(kbId, file);
      setReceipt(result);
      if (result.outcome === 'IMPORTED') onImported();
    } catch (err) {
      setError(getErrorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  return <section className="space-y-3">
    <h3 className="font-semibold">Excel 导入</h3>
    <p className="dark-text-muted text-sm">使用单工作表 .xlsx，每行一条记录，同一单元格内换行填写多条问法。每次最多 1,000 条、5 MiB。</p>
    <form className="flex flex-wrap items-center gap-3" onSubmit={submit}>
      <button type="button" className={button} disabled={busy} onClick={download}>下载样表</button>
      <input type="file" aria-label="选择 Excel 工作簿" accept=".xlsx" disabled={busy}
        onChange={e => { setFile(e.target.files?.[0] ?? null); setReceipt(null); setError(''); }} />
      <button className={button} disabled={!file || busy}>导入 Excel</button>
    </form>
    {error && <p role="alert" className="text-red-600">{error}</p>}
    {receipt && <div className="space-y-2">
      <p role="status">{outcomes[receipt.outcome]} · 本次新增 {receipt.addedRows} 条
        {receipt.importId !== null && <> · 首次导入 {receipt.importedRows} 条 · 批次 #{receipt.importId}</>}</p>
      {receipt.errors.length > 0 && <table className="w-full text-left text-sm">
        <thead><tr><th>Excel 行</th><th>列</th><th>原因</th></tr></thead>
        <tbody>{receipt.errors.map((item, i) => <tr key={i}><td>{item.row ?? '工作簿'}</td>
          <td>{item.column ?? '—'}</td><td>{item.reason}</td></tr>)}</tbody>
      </table>}
    </div>}
  </section>;
}
