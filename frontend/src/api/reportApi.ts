import axios from 'axios';
import {
  exportFallbackReportCsv,
  getFallbackAiAuditLogs,
  getFallbackReportFilterOptions,
  getFallbackReportOverview,
  getFallbackSystemAuditLogs,
} from '../data/fallbackReportData';
import type { DataResult } from '../types/clinic';
import type {
  AiAuditLogFilter,
  AiAuditLogItem,
  ReportCsvExportResult,
  ReportCsvType,
  ReportFilter,
  ReportFilterOptions,
  ReportOverviewResponse,
  SystemAuditLogItem,
} from '../types/report';
import { ensureUtf8Bom } from '../utils/csvExport';
import { httpClient } from './httpClient';

interface PageLike<T> {
  content?: T[];
}

function unwrapList<T>(raw: T[] | PageLike<T>): T[] {
  if (Array.isArray(raw)) return raw;
  if (raw && Array.isArray(raw.content)) return raw.content;
  return [];
}

function shouldUseReportFallback(error: unknown): boolean {
  if (!axios.isAxiosError(error)) return false;
  if (!error.response) return true;
  const status = error.response.status;
  return status === 404 || status === 405 || status === 501;
}

function extractFileName(contentDisposition: string | undefined, fallbackName: string): string {
  if (!contentDisposition) return fallbackName;
  const utf8Match = contentDisposition.match(/filename\*=UTF-8''([^;]+)/i);
  if (utf8Match?.[1]) {
    try {
      return decodeURIComponent(utf8Match[1].trim());
    } catch {
      return utf8Match[1].trim();
    }
  }
  const simpleMatch = contentDisposition.match(/filename="?([^";]+)"?/i);
  return simpleMatch?.[1]?.trim() || fallbackName;
}

export const reportApi = {
  async getFilterOptions(): Promise<DataResult<ReportFilterOptions>> {
    try {
      const [specialtiesRes, doctorsRes] = await Promise.all([
        httpClient.get<Array<{ id: number; name: string }> | PageLike<{ id: number; name: string }>>(
          '/specialties',
        ),
        httpClient.get<
          Array<{ id: number; fullName: string; specialtyId?: number }> | PageLike<{ id: number; fullName: string; specialtyId?: number }>
        >('/doctors'),
      ]);

      const specialties = unwrapList(specialtiesRes.data).map((item) => ({
        id: item.id,
        label: item.name,
      }));
      const doctors = unwrapList(doctorsRes.data).map((item) => ({
        id: item.id,
        label: item.fullName,
        specialtyId: item.specialtyId,
      }));

      if (specialties.length === 0 && doctors.length === 0) {
        return { data: getFallbackReportFilterOptions(), isFallback: true };
      }

      return { data: { specialties, doctors }, isFallback: false };
    } catch (error) {
      if (shouldUseReportFallback(error)) {
        return { data: getFallbackReportFilterOptions(), isFallback: true };
      }
      return { data: getFallbackReportFilterOptions(), isFallback: true };
    }
  },

  async getOverview(filter: ReportFilter): Promise<DataResult<ReportOverviewResponse>> {
    try {
      const params: Record<string, string | number> = {
        fromDate: filter.fromDate,
        toDate: filter.toDate,
      };
      if (filter.specialtyId) params.specialtyId = filter.specialtyId;
      if (filter.doctorId) params.doctorId = filter.doctorId;

      const { data } = await httpClient.get<ReportOverviewResponse>('/reports/overview', { params });
      return { data, isFallback: false };
    } catch (error) {
      if (shouldUseReportFallback(error)) {
        return { data: getFallbackReportOverview(filter), isFallback: true };
      }
      throw error;
    }
  },

  async exportCsv(
    filter: ReportFilter,
    reportType: ReportCsvType = 'APPOINTMENTS',
  ): Promise<DataResult<ReportCsvExportResult>> {
    try {
      const params: Record<string, string | number> = {
        fromDate: filter.fromDate,
        toDate: filter.toDate,
        reportType,
      };
      if (filter.specialtyId) params.specialtyId = filter.specialtyId;
      if (filter.doctorId) params.doctorId = filter.doctorId;

      const response = await httpClient.get<string>('/reports/export/csv', {
        params,
        responseType: 'text',
      });

      const content = ensureUtf8Bom(typeof response.data === 'string' ? response.data : String(response.data ?? ''));
      const lines = content
        .replace(/^\uFEFF/, '')
        .split(/\r?\n/)
        .filter((line) => line.trim().length > 0);
      const rowCount = Math.max(0, lines.length - 1);
      const defaultName =
        reportType === 'DOCTOR_SUMMARY'
          ? `bao-cao-hieu-suat-bac-si_${filter.fromDate}_${filter.toDate}.csv`
          : `bao-cao-lich-kham_${filter.fromDate}_${filter.toDate}.csv`;
      const fileName = extractFileName(
        response.headers['content-disposition'] as string | undefined,
        defaultName,
      );

      return {
        data: { fileName, content, rowCount, reportType },
        isFallback: false,
      };
    } catch (error) {
      if (shouldUseReportFallback(error)) {
        return { data: exportFallbackReportCsv(filter, reportType), isFallback: true };
      }
      throw error;
    }
  },

  async getAiAuditLogs(filter?: AiAuditLogFilter): Promise<DataResult<AiAuditLogItem[]>> {
    try {
      const params: Record<string, string | number | boolean> = { page: 0, size: 100 };
      if (filter?.featureType && filter.featureType !== 'ALL') {
        params.featureType = filter.featureType;
      }
      if (filter?.status && filter.status !== 'ALL') {
        params.status = filter.status;
      }
      if (filter?.emergencyOnly) {
        params.isEmergencyTriggered = true;
      }
      if (filter?.keyword?.trim()) {
        params.keyword = filter.keyword.trim();
      }

      const { data } = await httpClient.get<AiAuditLogItem[] | PageLike<AiAuditLogItem>>(
        '/admin/ai-audit-logs',
        { params },
      );
      return { data: unwrapList(data), isFallback: false };
    } catch (error) {
      if (shouldUseReportFallback(error)) {
        return { data: getFallbackAiAuditLogs(filter), isFallback: true };
      }
      throw error;
    }
  },

  async getSystemAuditLogs(keyword?: string): Promise<DataResult<SystemAuditLogItem[]>> {
    try {
      const params: Record<string, string | number> = { page: 0, size: 100 };
      if (keyword?.trim()) {
        params.keyword = keyword.trim();
      }

      const { data } = await httpClient.get<SystemAuditLogItem[] | PageLike<SystemAuditLogItem>>(
        '/admin/system-audit-logs',
        { params },
      );
      return { data: unwrapList(data), isFallback: false };
    } catch (error) {
      if (shouldUseReportFallback(error)) {
        return { data: getFallbackSystemAuditLogs(keyword), isFallback: true };
      }
      throw error;
    }
  },
};
