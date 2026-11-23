export interface RecordKbInput {
  name: string;
  description: string | null;
}

export interface RecordKb extends RecordKbInput {
  kbId: number;
  recordCount: number;
  statusCounts: Record<'PENDING' | 'PROCESSING' | 'READY' | 'FAILED', number>;
}

export interface RecordKbPage {
  items: RecordKb[];
  page: number;
  size: number;
  total: number;
}

export interface RecordFields {
  title: string;
  content: string;
  features: string[];
}

export interface KbRecord extends RecordFields {
  kbId: number;
  recordId: number;
  version: number;
  indexStatus: keyof RecordKb['statusCounts'];
  indexError: string | null;
}

export interface KbRecordPage {
  items: KbRecord[];
  page: number;
  size: number;
  total: number;
}

export interface RecordSearchHit {
  recordId: number;
  title: string;
  content: string;
  matchedRoutes: ('QA' | 'QQ')[];
  bestFeature: { ordinal: number; text: string } | null;
  qaScore: number | null;
  qqScore: number | null;
  score: number;
}

export interface RecordImportReceipt {
  outcome: 'IMPORTED' | 'REPLAYED' | 'REJECTED';
  importId: number | null;
  importedRows: number;
  addedRows: number;
  errors: { row: number | null; column: string | null; reason: string }[];
}
