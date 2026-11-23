import { useEffect, useState, type FormEvent } from 'react';
import { kbRecordApi, RecordVersionConflict } from '../api/kbRecord';
import { getErrorMessage } from '../api/request';
import type { KbRecord, KbRecordPage, RecordFields } from '../types/recordKb';
import ConfirmDialog from './ConfirmDialog';

const input = 'dark-input mt-1 block w-full rounded-lg px-3 py-2';
const button = 'btn-secondary rounded-lg px-3 py-2 disabled:opacity-50';
export const recordStatusNames = { PENDING: '待索引', PROCESSING: '索引中', READY: '可检索', FAILED: '索引失败' };

function RecordText({ record }: { record: KbRecord }) {
  return <div className="space-y-2 break-words">
    <h4 className="font-semibold">{record.title}</h4>
    <p className="whitespace-pre-wrap">{record.content}</p>
    <p>问法（{record.features.length}）</p>
    <ol className="list-inside list-decimal">{record.features.map(f => <li key={f}>{f}</li>)}</ol>
    <small>版本 {record.version} · {recordStatusNames[record.indexStatus]}</small>
    {record.indexError && <p role="alert">{record.indexError}</p>}
  </div>;
}

function Editor({ kbId, record, onClose, onSaved }: {
  kbId: number;
  record?: KbRecord;
  onClose: () => void;
  onSaved: (result: KbRecord) => void;
}) {
  const [draft, setDraft] = useState<RecordFields>({
    title: record?.title ?? '', content: record?.content ?? '', features: record?.features ?? [],
  });
  const [version, setVersion] = useState(record?.version);
  const [conflict, setConflict] = useState(false);
  const [latest, setLatest] = useState<KbRecord | null>(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  async function save(event: FormEvent) {
    event.preventDefault();
    if (busy || conflict) return;
    setBusy(true);
    setError('');
    try {
      const saved = record && version !== undefined
        ? await kbRecordApi.update(kbId, record.recordId, draft, version)
        : await kbRecordApi.create(kbId, draft);
      onSaved(saved);
    } catch (err) {
      setError(getErrorMessage(err));
      if (err instanceof RecordVersionConflict) {
        setLatest(null);
        setConflict(true);
      }
    } finally { setBusy(false); }
  }

  async function readLatest() {
    if (!record) return;
    setBusy(true);
    try { setLatest(await kbRecordApi.get(kbId, record.recordId)); }
    catch (err) { setError(getErrorMessage(err)); }
    finally { setBusy(false); }
  }

  return <form onSubmit={save} className="dark-card space-y-4 p-4">
    <h3 className="text-lg">{record ? '编辑记录' : '新增记录'}</h3>
    <fieldset disabled={busy} className="space-y-3">
      <label className="block">标题<input required className={input} value={draft.title}
        onChange={e => setDraft({ ...draft, title: e.target.value })} /></label>
      <label className="block">正文<textarea required rows={6} className={input} value={draft.content}
        onChange={e => setDraft({ ...draft, content: e.target.value })} /></label>
      <fieldset className="space-y-2"><legend>问法</legend>
        {draft.features.map((text, i) => <div key={i} className="flex gap-2">
          <input aria-label={`问法 ${i + 1}`} className={input} value={text}
            onChange={e => setDraft({ ...draft, features: draft.features.map((f, n) => n === i ? e.target.value : f) })} />
          <button type="button" className={button} aria-label={`移除问法 ${i + 1}`}
            onClick={() => setDraft({ ...draft, features: draft.features.filter((_, n) => n !== i) })}>移除</button>
        </div>)}
        <button type="button" className={button} onClick={() => setDraft({ ...draft, features: [...draft.features, ''] })}>添加问法</button>
      </fieldset>
      {error && <p role="alert" className="text-red-600">{error}</p>}
      {conflict && <div className="space-y-2 rounded-lg border p-3">
        <p>草稿已保留。读取最新记录后，可以对照修改上方草稿。</p>
        <button type="button" className={button} onClick={readLatest}>读取最新记录</button>
        {latest && <><RecordText record={latest} />
          <button type="button" className={button} onClick={() => {
            setVersion(latest.version); setConflict(false); setError('');
          }}>已核对，基于版本 {latest.version} 继续编辑</button></>}
      </div>}
      <div className="flex gap-2">
        <button className="btn-primary rounded-lg px-4 py-2" disabled={conflict}>保存记录</button>
        <button type="button" className={button} onClick={onClose}>取消</button>
      </div>
    </fieldset>
  </form>;
}

type View = { kind: 'list' } | { kind: 'create' } | { kind: 'detail'; recordId: number } | { kind: 'edit'; record: KbRecord };

export default function KbRecords({ kbId, revision, onChange }: { kbId: number; revision: number; onChange: () => void }) {
  const [page, setPage] = useState(0);
  const [data, setData] = useState<KbRecordPage | null>(null);
  const [view, setView] = useState<View>({ kind: 'list' });
  const [detail, setDetail] = useState<KbRecord | null>(null);
  const detailId = view.kind === 'detail' ? view.recordId : null;
  const [deleting, setDeleting] = useState<KbRecord | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    let current = true;
    setData(null);
    setError('');
    kbRecordApi.list(kbId, page).then(result => {
      if (!current) return;
      if (result.items.length === 0 && page > 0) setPage(Math.max(0, Math.ceil(result.total / result.size) - 1));
      else setData(result);
    }).catch(err => { if (current) setError(getErrorMessage(err)); });
    return () => { current = false; };
  }, [kbId, page, revision]);


  useEffect(() => {
    if (detailId === null) return;
    let current = true;
    setDetail(null);
    kbRecordApi.get(kbId, detailId)
      .then(result => { if (current) setDetail(result); })
      .catch(err => {
        if (current) {
          setView({ kind: 'list' });
          setError(getErrorMessage(err));
        }
      });
    return () => { current = false; };
  }, [kbId, detailId, revision]);

  async function retry(record: KbRecord) {
    if (busy) return;
    setBusy(true);
    setError('');
    try {
      await kbRecordApi.retry(kbId, record.recordId, record.version);
      onChange();
    } catch (err) {
      setError(getErrorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  async function remove() {
    if (!deleting) return;
    setBusy(true);
    try {
      await kbRecordApi.remove(kbId, deleting.recordId);
      setView({ kind: 'list' });
      onChange();
    } catch (err) { setError(getErrorMessage(err)); }
    finally { setDeleting(null); setBusy(false); }
  }

  const close = () => setView({ kind: 'list' });
  return <section className="space-y-3">
    {error && <p role="alert" className="text-red-600">{error}</p>}
    {view.kind === 'list' && <>
      <button className={button} disabled={busy} onClick={() => setView({ kind: 'create' })}>新增记录</button>
      {data && <>
        {!data.items.length && <p>暂无记录</p>}
        <ul className="divide-y">{data.items.map(r => <li key={r.recordId} className="flex items-center justify-between gap-2 py-2">
          <button disabled={busy} className="break-words text-left underline" onClick={() => {
            setError(''); setDetail(null); setView({ kind: 'detail', recordId: r.recordId });
          }}>{r.title}</button>
          <small>#{r.recordId} · {recordStatusNames[r.indexStatus]}</small>
        </li>)}</ul>
        <div className="flex items-center gap-3">
          <button className={button} disabled={busy || page === 0} onClick={() => setPage(page - 1)}>上一页</button>
          <span>第 {page + 1} 页 · 共 {data.total} 条记录</span>
          <button className={button} disabled={busy || (page + 1) * data.size >= data.total} onClick={() => setPage(page + 1)}>下一页</button>
        </div>
      </>}
    </>}
    {view.kind === 'detail' && !detail && <p role="status">加载记录中…</p>}
    {view.kind === 'detail' && detail && <>
      <RecordText record={detail} />
      <div className="flex gap-2">
        {detail.indexStatus === 'FAILED' &&
          <button className={button} disabled={busy} onClick={() => retry(detail)}>重试索引</button>}
        <button className={button} disabled={busy} onClick={() => setView({ kind: 'edit', record: detail })}>编辑记录</button>
        <button className={button} disabled={busy} onClick={() => setDeleting(detail)}>删除记录</button>
        <button className={button} disabled={busy} onClick={close}>返回记录列表</button>
      </div>
    </>}
    {(view.kind === 'create' || view.kind === 'edit') && <Editor kbId={kbId}
      record={view.kind === 'edit' ? view.record : undefined} onClose={close} onSaved={saved => {
        if (view.kind === 'create') setPage(0);
        setDetail(saved); setView({ kind: 'detail', recordId: saved.recordId }); onChange();
      }} />}
    <ConfirmDialog open={deleting !== null} title="删除记录" message={`确定删除记录“${deleting?.title ?? ''}”？`}
      confirmText="确定删除" confirmVariant="danger" loading={busy} onCancel={() => setDeleting(null)} onConfirm={remove} />
  </section>;
}
