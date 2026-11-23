export const ROUTES = {
  interview: '/interview',
  interviewCreate: (requestId: string) => `/interview/create/${requestId}`,
  interviewSession: (sessionId: string) => `/interview/session/${sessionId}`,
  resumeUpload: '/upload',
  resumeHistory: '/history',
  knowledgebaseUpload: '/knowledgebase/upload',
  recordKbs: '/record-kbs',
  recordKb: (id: number) => `/record-kbs/${id}`,
} as const;

export const ROUTE_PATTERNS = {
  recordKb: 'record-kbs/:kbId',
  interviewCreate: 'interview/create/:requestId',
  interviewSession: 'interview/session/:activeSessionId',
} as const;
