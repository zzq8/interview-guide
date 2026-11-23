import { request, type Result } from './request';
import type { KbRecord, KbRecordPage, RecordFields } from '../types/recordKb';

export class RecordVersionConflict extends Error {}

const records = (kbId: number) => `/api/record-kbs/${kbId}/records`;

export const kbRecordApi = {
  list: (kbId: number, page: number) => request.get<KbRecordPage>(records(kbId), { params: { page } }),
  get: (kbId: number, id: number) => request.get<KbRecord>(`${records(kbId)}/${id}`),
  create: (kbId: number, fields: RecordFields) => request.post<KbRecord>(records(kbId), fields),
  async update(kbId: number, id: number, fields: RecordFields, version: number) {
    const result = await request.put<Result<KbRecord>>(`${records(kbId)}/${id}`, { ...fields, version }, {
      skipResultTransform: true,
    });
    if (result.code === 409) throw new RecordVersionConflict(result.message);
    if (result.code !== 200) throw new Error(result.message || '保存失败');
    return result.data;
  },
  retry: (kbId: number, id: number, version: number) =>
    request.post<KbRecord>(`${records(kbId)}/${id}/retry`, { version }),
  remove: (kbId: number, id: number) => request.delete<null>(`${records(kbId)}/${id}`),
};
