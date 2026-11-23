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
