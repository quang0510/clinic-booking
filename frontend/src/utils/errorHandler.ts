import axios from 'axios';
import type { ApiErrorResponse, NormalizedApiError } from '../types/api';

export function normalizeApiError(error: unknown): NormalizedApiError {
  if (axios.isAxiosError<ApiErrorResponse>(error)) {
    const response = error.response;

    if (!response) {
      return {
        status: 0,
        errorCode: 'NETWORK_ERROR',
        message: 'Không thể kết nối tới máy chủ. Vui lòng kiểm tra mạng hoặc thử lại sau.',
        fieldErrors: {},
      };
    }

    const data = response.data;
    const fieldErrors: Record<string, string> = {};

    if (Array.isArray(data?.fieldErrors)) {
      for (const item of data.fieldErrors) {
        if (item?.field && item?.message && !fieldErrors[item.field]) {
          fieldErrors[item.field] = item.message;
        }
      }
    }

    const fallbackMessage =
      response.status === 401
        ? 'Phiên đăng nhập không hợp lệ hoặc đã hết hạn.'
        : response.status === 403
          ? 'Bạn không có quyền thực hiện thao tác này.'
          : response.status === 423
            ? 'Tài khoản tạm thời bị khóa do đăng nhập sai nhiều lần. Vui lòng thử lại sau 15 phút.'
            : response.status === 429
              ? 'Bạn đã đạt giới hạn 10 lần gợi ý AI hôm nay, vui lòng tự chọn chuyên khoa.'
              : 'Đã xảy ra lỗi khi xử lý yêu cầu. Vui lòng thử lại.';

    return {
      status: data?.status ?? response.status,
      errorCode: data?.errorCode ?? 'API_ERROR',
      message: data?.message || fallbackMessage,
      fieldErrors,
    };
  }

  if (error instanceof Error) {
    return {
      status: 0,
      errorCode: 'CLIENT_ERROR',
      message: error.message,
      fieldErrors: {},
    };
  }

  return {
    status: 0,
    errorCode: 'UNKNOWN_ERROR',
    message: 'Đã xảy ra lỗi không xác định. Vui lòng thử lại.',
    fieldErrors: {},
  };
}
