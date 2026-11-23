import { useEffect, useState, type FormEvent } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { ArrowLeft, ChevronRight, Library, Pencil, Plus, Trash2 } from 'lucide-react';
import { LibraryNotFound, recordKbApi } from '../api/recordKb';
import { getErrorMessage } from '../api/request';
import KbRecords, { recordStatusNames as statusNames } from '../components/KbRecords';
import KbExcelImport from '../components/KbExcelImport';
import KbSearch from '../components/KbSearch';
import ConfirmDialog from '../components/ConfirmDialog';
import { ROUTES } from '../constants/routes';
import type { RecordKb, RecordKbInput, RecordKbPage as PageData } from '../types/recordKb';

const primary = 'btn-primary inline-flex items-center gap-2 rounded-lg px-4 py-2 disabled:opacity-50';
const secondary = 'btn-secondary inline-flex items-center gap-2 rounded-lg px-4 py-2 disabled:opacity-50';
const input = 'dark-input mt-1 block w-full rounded-lg px-3 py-2';

function LibraryForm({ library, onSave, onCancel }: {
  library?: RecordKb;
  onSave: (input: RecordKbInput) => Promise<void>;
  onCancel: () => void;
}) {
  const [name, setName] = useState(library?.name ?? '');
  const [description, setDescription] = useState(library?.description ?? '');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (!name.trim()) {
      setError('请输入库名称');
      return;
    }
    setSaving(true);
    setError('');
    try {
      await onSave({ name: name.trim(), description: description.trim() || null });
    } catch (err) {
      setError(getErrorMessage(err));
    } finally {
      setSaving(false);
    }
  }

  return (
    <form onSubmit={submit} className="dark-card space-y-4 p-6">
      <h2 className="text-xl">{library ? '编辑知识库' : '新建知识库'}</h2>
      <label className="block">库名称
        <input required autoFocus className={input} value={name} onChange={e => setName(e.target.value)} disabled={saving} />
      </label>
      <label className="block">说明
        <textarea rows={3} className={input} value={description} onChange={e => setDescription(e.target.value)} disabled={saving} />
      </label>
      {error && <p role="alert" className="text-red-600">{error}</p>}
      <div className="flex gap-2">
        <button className={primary} disabled={saving}>{saving ? '保存中…' : '保存'}</button>
        <button type="button" className={secondary} onClick={onCancel} disabled={saving}>取消</button>
      </div>
    </form>
  );
}

function LibraryList() {
  const navigate = useNavigate();
  const [page, setPage] = useState(0);
  const [data, setData] = useState<PageData | null>(null);
  const [error, setError] = useState('');
  const [creating, setCreating] = useState(false);

  useEffect(() => {
    let current = true;
    setData(null);
    setError('');
    recordKbApi.list(page)
      .then(result => { if (current) setData(result); })
      .catch(err => { if (current) setError(getErrorMessage(err)); });
    return () => { current = false; };
  }, [page]);

  return (
    <section className="mx-auto max-w-5xl space-y-6">
      <header className="flex items-center justify-between gap-4">
        <h1 className="text-3xl">结构化知识库</h1>
        {!creating && <button className={primary} onClick={() => setCreating(true)}><Plus size={18} />新建知识库</button>}
      </header>
      {creating && <LibraryForm onCancel={() => setCreating(false)} onSave={async fields => {
        const library = await recordKbApi.create(fields);
        navigate(ROUTES.recordKb(library.kbId));
      }} />}
      {error && <p role="alert" className="text-red-600">{error}</p>}
      {!error && !data && <p role="status">加载中…</p>}
      {data && (
        <div className="dark-card overflow-hidden">
          <ul className="divide-y divide-slate-200 dark:divide-slate-700">
            {data.items.map(library => (
              <li key={library.kbId}>
                <Link to={ROUTES.recordKb(library.kbId)} className="flex items-center gap-4 px-6 py-4 hover:bg-primary-50 dark:hover:bg-slate-700">
                  <Library className="shrink-0 text-primary-500" />
                  <div className="min-w-0 flex-1">
                    <span className="block break-words font-semibold">{library.name}</span>
                    {library.description && <span className="dark-text-muted block truncate text-sm">{library.description}</span>}
                  </div>
                  <span className="dark-text-muted text-sm">#{library.kbId} · {library.recordCount} 条记录</span>
                  <ChevronRight size={16} />
                </Link>
              </li>
            ))}
          </ul>
          {data.items.length === 0 && <p className="dark-text-muted p-6">{page === 0 ? '暂无知识库' : '本页没有知识库'}</p>}
          <footer className="flex flex-wrap items-center justify-between gap-3 border-t border-slate-200 p-4 dark:border-slate-700">
            <span className="dark-text-muted text-sm">共 {data.total} 个库 · 第 {page + 1} 页</span>
            <div className="flex gap-2">
              <button className={secondary} disabled={page === 0} onClick={() => setPage(page - 1)}>上一页</button>
              <button className={secondary} disabled={(page + 1) * data.size >= data.total} onClick={() => setPage(page + 1)}>下一页</button>
            </div>
          </footer>
        </div>
      )}
    </section>
  );
}


function LibraryDetail({ id }: { id: string }) {
  const navigate = useNavigate();
  const [library, setLibrary] = useState<RecordKb | null>(null);
  const [error, setError] = useState('');
  const [editing, setEditing] = useState(false);
  const [confirming, setConfirming] = useState(false);
  const [busy, setBusy] = useState(false);
  const [revision, setRevision] = useState(0);
  function showReadError(err: unknown) {
    if (err instanceof LibraryNotFound) setLibrary(null);
    setError(getErrorMessage(err));
  }

  useEffect(() => {
    let current = true;
    recordKbApi.get(id)
      .then(result => {
        if (current) { setLibrary(result); setError(''); }
      })
      .catch(err => { if (current) showReadError(err); });
    return () => { current = false; };
  }, [id, revision]);

  async function prepareDelete() {
    setBusy(true);
    setError('');
    try {
      setLibrary(await recordKbApi.get(id));
      setConfirming(true);
    } catch (err) {
      showReadError(err);
    } finally {
      setBusy(false);
    }
  }

  async function remove() {
    if (!library) return;
    setBusy(true);
    try {
      await recordKbApi.remove(library.kbId);
      navigate(ROUTES.recordKbs, { replace: true });
    } catch (err) {
      setError(getErrorMessage(err));
      setConfirming(false);
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className="mx-auto max-w-5xl space-y-6">
      <Link className="dark-text-muted inline-flex items-center gap-2" to={ROUTES.recordKbs}><ArrowLeft size={16} />返回知识库列表</Link>
      {error && <p role="alert" className="text-red-600">{error}</p>}
      {!library && !error && <p role="status">加载中…</p>}
      {library && <>
        <header className="flex flex-wrap items-start justify-between gap-4">
          <div className="min-w-0">
            <h1 className="break-words text-3xl">{library.name}</h1>
            {library.description && <p className="dark-text-muted mt-2 whitespace-pre-wrap break-words">{library.description}</p>}
          </div>
          {!editing && <div className="flex gap-2">
            <button className={secondary} disabled={busy} onClick={() => setEditing(true)}><Pencil size={16} />编辑知识库</button>
            <button className={secondary} disabled={busy} onClick={prepareDelete}><Trash2 size={16} />删除知识库</button>
          </div>}
        </header>
        {editing && <LibraryForm library={library} onCancel={() => setEditing(false)} onSave={async fields => {
          setLibrary(await recordKbApi.update(library.kbId, fields));
          setError('');
          setEditing(false);
        }} />}
        <section className="dark-card space-y-5 p-6">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <h2 className="text-xl">记录（{library.recordCount}）</h2>
            <div className="flex gap-2">
              <button className={secondary} onClick={() => setRevision(r => r + 1)}>刷新状态</button>
            </div>
          </div>
          <dl className="grid grid-cols-2 gap-4 sm:grid-cols-4">
            {(Object.keys(statusNames) as (keyof typeof statusNames)[]).map(status => (
              <div key={status}><dt className="dark-text-muted text-sm">{statusNames[status]}</dt><dd className="mt-1 text-xl font-semibold">{library.statusCounts[status]}</dd></div>
            ))}
          </dl>
          <KbExcelImport kbId={library.kbId} onImported={() => setRevision(r => r + 1)} />
          <KbRecords revision={revision} kbId={library.kbId} onChange={() => setRevision(r => r + 1)} />
        </section>
        <KbSearch kbId={library.kbId} />
        <ConfirmDialog open={confirming} title="删除知识库" message={`确定删除“${library.name}”及其中的 ${library.recordCount} 条记录？`}
          confirmText="确定删除" confirmVariant="danger" onCancel={() => setConfirming(false)} onConfirm={remove} loading={busy} />
      </>}
    </section>
  );
}

export default function RecordKbPage() {
  const { kbId } = useParams();
  return kbId ? <LibraryDetail key={kbId} id={kbId} /> : <LibraryList />;
}
