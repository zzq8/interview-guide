import { useState, type FormEvent } from 'react';
import { recordKbApi } from '../api/recordKb';
import { getErrorMessage } from '../api/request';
import type { RecordSearchHit } from '../types/recordKb';

export default function KbSearch({ kbId }: { kbId: number }) {
  const [question, setQuestion] = useState('');
  const [topK, setTopK] = useState('5');
  const [hits, setHits] = useState<RecordSearchHit[] | null>(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  async function search(event: FormEvent) {
    event.preventDefault();
    if (busy) return;
    setError('');
    setHits(null);
    setBusy(true);
    try {
      setHits(await recordKbApi.search(kbId, question.trim(), Number(topK)));
    } catch (err) {
      setError(getErrorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  return <section className="dark-card space-y-4 p-6">
    <h2 className="text-xl">库内检索</h2>
    <form onSubmit={search} className="flex flex-wrap items-end gap-3">
      <label className="min-w-48 flex-1">问题
        <input className="dark-input mt-1 w-full rounded-lg px-3 py-2" required value={question}
          disabled={busy} onChange={e => setQuestion(e.target.value)} />
      </label>
      <label>结果数
        <input type="number" min={1} max={20} required className="dark-input mt-1 block w-20 rounded-lg px-3 py-2"
          disabled={busy} value={topK} onChange={e => setTopK(e.target.value)} />
      </label>
      <button className="btn-primary rounded-lg px-4 py-2" disabled={busy || !question.trim()}>
        {busy ? '检索中…' : '检索'}
      </button>
    </form>
    {error && <p role="alert" className="text-red-600">{error}</p>}
    {hits?.length === 0 && <p role="status">没有匹配记录</p>}
    {hits && hits.length > 0 && <ol className="divide-y">
      {hits.map(hit => <li key={hit.recordId} className="space-y-2 py-4">
        <h3 className="font-semibold">{hit.title}</h3>
        <p className="whitespace-pre-wrap break-words">{hit.content}</p>
        <p className="dark-text-muted text-sm">#{hit.recordId} · 命中 {hit.matchedRoutes.join('、')} · 综合分 {hit.score.toFixed(4)}
          {hit.qaScore !== null && <> · QA {hit.qaScore.toFixed(4)}</>}
          {hit.qqScore !== null && <> · QQ {hit.qqScore.toFixed(4)}</>}</p>
        {hit.bestFeature && <p>最佳问法（第 {hit.bestFeature.ordinal} 条）　{hit.bestFeature.text}</p>}
      </li>)}
    </ol>}
  </section>;
}
