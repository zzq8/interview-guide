import { request } from './request';
import type { RecordKb, RecordKbInput, RecordKbPage, RecordSearchHit, RecordImportReceipt } from '../types/recordKb';

const collection = '/api/record-kbs';
export const recordKbApi = {
  list: (page: number) => request.get<RecordKbPage>(collection, { params: { page, size: 20 } }),
  get: (id: string | number) => request.get<RecordKb>(`${collection}/${id}`),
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
  template: (id: number) => request.download(`${collection}/${id}/imports/template`),
};
