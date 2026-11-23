import { request } from './request';
import type { RecordKb, RecordKbInput, RecordKbPage } from '../types/recordKb';

const collection = '/api/record-kbs';
export const recordKbApi = {
  list: (page: number) => request.get<RecordKbPage>(collection, { params: { page, size: 20 } }),
  get: (id: string | number) => request.get<RecordKb>(`${collection}/${id}`),
  create: (input: RecordKbInput) => request.post<RecordKb>(collection, input),
  update: (id: number, input: RecordKbInput) => request.put<RecordKb>(`${collection}/${id}`, input),
  remove: (id: number) => request.delete<null>(`${collection}/${id}`),
};
