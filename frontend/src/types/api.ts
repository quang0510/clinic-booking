export interface FieldErrorDetail {
  field: string;
  message: string;
}

export interface ApiErrorResponse {
  timestamp: string;
  status: number;
  errorCode: string;
  message: string;
  path: string;
  fieldErrors?: FieldErrorDetail[] | null;
}

export interface NormalizedApiError {
  status: number;
  errorCode: string;
  message: string;
  fieldErrors: Record<string, string>;
}
