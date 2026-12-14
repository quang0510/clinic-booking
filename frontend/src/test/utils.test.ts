import { AxiosError, AxiosHeaders } from 'axios';
import { describe, expect, it } from 'vitest';
import { formatDateTimeVN, formatDateVN, formatTimeVN } from '../utils/dateTime';
import { normalizeApiError } from '../utils/errorHandler';

describe('dateTime & errorHandler utilities', () => {
  it('định dạng ngày giờ chuẩn theo múi giờ Asia/Ho_Chi_Minh (+07:00)', () => {
    const isoUtc = '2026-12-14T02:30:00Z'; // 09:30 giờ Việt Nam
    expect(formatDateVN(isoUtc)).toBe('14/12/2026');
    expect(formatTimeVN(isoUtc)).toBe('09:30');
    expect(formatDateTimeVN(isoUtc)).toBe('14/12/2026 09:30');
  });

  it('chuyển đổi ApiErrorResponse kèm fieldErrors thành map theo tên trường', () => {
    const axiosError = new AxiosError(
      'Bad Request',
      'ERR_BAD_REQUEST',
      undefined,
      undefined,
      {
        status: 400,
        statusText: 'Bad Request',
        headers: {},
        config: { headers: new AxiosHeaders() },
        data: {
          timestamp: '2026-12-14T10:00:00+07:00',
          status: 400,
          errorCode: 'VALIDATION_ERROR',
          message: 'Dữ liệu đầu vào không hợp lệ.',
          path: '/api/v1/auth/register',
          fieldErrors: [
            { field: 'email', message: 'Email đã tồn tại.' },
            { field: 'phone', message: 'Số điện thoại không hợp lệ.' },
          ],
        },
      },
    );

    const normalized = normalizeApiError(axiosError);
    expect(normalized.status).toBe(400);
    expect(normalized.errorCode).toBe('VALIDATION_ERROR');
    expect(normalized.fieldErrors.email).toBe('Email đã tồn tại.');
    expect(normalized.fieldErrors.phone).toBe('Số điện thoại không hợp lệ.');
  });

  it('trả thông báo thân thiện khi mất kết nối mạng', () => {
    const networkError = new AxiosError('Network Error', 'ERR_NETWORK');
    const normalized = normalizeApiError(networkError);
    expect(normalized.errorCode).toBe('NETWORK_ERROR');
    expect(normalized.message).toContain('Không thể kết nối tới máy chủ');
  });
});
