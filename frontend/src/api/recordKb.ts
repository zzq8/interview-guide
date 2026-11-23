import { request, type Result } from './request';
import type { RecordKb, RecordKbInput, RecordKbPage, RecordSearchHit, RecordImportReceipt } from '../types/recordKb';

export class LibraryNotFound extends Error {}

const collection = '/api/record-kbs';
export const recordKbApi = {
  list: (page: number) => request.get<RecordKbPage>(collection, { params: { page, size: 20 } }),
  async get(id: string | number) {
    const result = await request.get<Result<RecordKb>>(`${collection}/${id}`, { skipResultTransform: true });
    if (result.code === 404) throw new LibraryNotFound(result.message);
    if (result.code !== 200) throw new Error(result.message || '读取知识库失败');
    return result.data;
  },
  create: (input: RecordKbInput) => request.post<RecordKb>(collection, input),
  update: (id: number, input: RecordKbInput) => request.put<RecordKb>(`${collection}/${id}`, input),
  remove: (id: number) => request.delete<null>(`${collection}/${id}`),
  search: (id: number, question: string, topK: number) =>
    request.post<RecordSearchHit[]>(`${collection}/${id}/search`, { question, topK }),
  importWorkbook(id: number, file: File) {
    const form = new FormData();
    form.append('file', file);
    return request.upload<RecordImportReceipt>(`${collection}/${id}/imports`, form);
  },
};
