import {
  Activity,
  AlertOctagon,
  AlertTriangle,
  ArrowLeft,
  CheckCircle2,
  ClipboardList,
  Clock,
  FilePlus2,
  FileText,
  History,
  Lock,
  Pill,
  Plus,
  Printer,
  RefreshCw,
  Save,
  ShieldAlert,
  Sparkles,
  Stethoscope,
  Trash2,
  UserCheck,
  X,
} from 'lucide-react';
import { useCallback, useEffect, useMemo, useState, type FormEvent } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { aiApi } from '../../api/aiApi';
import { doctorApi } from '../../api/doctorApi';
import { AlertBanner } from '../../components/AlertBanner';
import {
  MANDATORY_RECORD_SUMMARY_DISCLAIMER,
  type MedicalRecordSummaryResponse,
} from '../../types/ai';
import type {
  DoctorAppointmentItem,
  DoctorMedicalRecord,
  PrescriptionDraftItem,
  SaveMedicalRecordRequest,
} from '../../types/doctor';
import { APPOINTMENT_STATUS_LABELS } from '../../types/patient';
import {
  formatDateTimeVN,
  formatDateVN,
  formatSlotTime,
} from '../../utils/dateTime';
import { normalizeApiError } from '../../utils/errorHandler';
import {
  detectMedicationAllergyWarning,
  validateAddendumForm,
  validateMedicalRecordForm,
} from '../../utils/validation';

interface VitalSignsForm {
  bp: string;
  hr: string;
  temp: string;
  spo2: string;
  weight: string;
}

const EMPTY_VITALS: VitalSignsForm = {
  bp: '',
  hr: '',
  temp: '',
  spo2: '',
  weight: '',
};

function parseVitalSigns(raw?: string | null): VitalSignsForm {
  if (!raw?.trim()) return { ...EMPTY_VITALS };
  const trimmed = raw.trim();

  if (trimmed.startsWith('{')) {
    try {
      const parsed = JSON.parse(trimmed) as Record<string, unknown>;
      return {
        bp: parsed.bp ? String(parsed.bp).replace(/\s*mmHg$/i, '') : '',
        hr: parsed.hr ? String(parsed.hr) : '',
        temp: parsed.temp ? String(parsed.temp) : '',
        spo2: parsed.spo2 ? String(parsed.spo2) : '',
        weight: parsed.weight ? String(parsed.weight) : '',
      };
    } catch {
      // ignore invalid JSON, parse as text below
    }
  }

  const bpMatch = trimmed.match(/HA:\s*([^|]+?)(?:\s*mmHg)?(?:\||$)/i);
  const hrMatch = trimmed.match(/Mạch:\s*([0-9.]+)/i);
  const tempMatch = trimmed.match(/Nhiệt độ:\s*([0-9.]+)/i);
  const spo2Match = trimmed.match(/SpO2:\s*([0-9.]+)/i);
  const weightMatch = trimmed.match(/Cân nặng:\s*([0-9.]+)/i);

  return {
    bp: bpMatch ? bpMatch[1].trim() : '',
    hr: hrMatch ? hrMatch[1].trim() : '',
    temp: tempMatch ? tempMatch[1].trim() : '',
    spo2: spo2Match ? spo2Match[1].trim() : '',
    weight: weightMatch ? weightMatch[1].trim() : '',
  };
}

function serializeVitalSigns(vitals: VitalSignsForm): string {
  const parts: string[] = [];
  if (vitals.bp.trim()) {
    const bpVal = vitals.bp.trim();
    parts.push(`HA: ${bpVal.toLowerCase().includes('mmhg') ? bpVal : `${bpVal} mmHg`}`);
  }
  if (vitals.hr.trim()) parts.push(`Mạch: ${vitals.hr.trim()} lần/phút`);
  if (vitals.temp.trim()) parts.push(`Nhiệt độ: ${vitals.temp.trim()}°C`);
  if (vitals.spo2.trim()) parts.push(`SpO2: ${vitals.spo2.trim()}%`);
  if (vitals.weight.trim()) parts.push(`Cân nặng: ${vitals.weight.trim()} kg`);
  return parts.join(' | ');
}

function hasNotableAllergy(allergies?: string | null): boolean {
  const trimmed = allergies?.trim() ?? '';
  if (!trimmed) return false;
  return !trimmed.toLowerCase().includes('không ghi nhận');
}

function getGenderLabel(gender?: string | null): string {
  if (gender === 'MALE') return 'Nam';
  if (gender === 'FEMALE') return 'Nữ';
  if (gender === 'OTHER') return 'Khác';
  return 'Chưa rõ';
}

export function DoctorEmrPage() {
  const { appointmentId } = useParams<{ appointmentId?: string }>();
  const navigate = useNavigate();

  const parsedAppointmentId = appointmentId ? Number(appointmentId) : null;

  // Chế độ danh sách chọn nhanh khi Bác sĩ bấm "/doctor/emr" trên Sidebar mà chưa truyền :appointmentId
  const [queueList, setQueueList] = useState<DoctorAppointmentItem[]>([]);
  const [queueLoading, setQueueLoading] = useState<boolean>(false);
  const [queueError, setQueueError] = useState<string | null>(null);

  // Chi tiết buổi khám đang mở (/doctor/emr/:appointmentId)
  const [appointment, setAppointment] = useState<DoctorAppointmentItem | null>(null);
  const [medicalRecord, setMedicalRecord] = useState<DoctorMedicalRecord | null>(null);
  const [historyRecords, setHistoryRecords] = useState<DoctorMedicalRecord[]>([]);
  const [pageLoading, setPageLoading] = useState<boolean>(false);
  const [pageError, setPageError] = useState<string | null>(null);
  const [isFallbackMode, setIsFallbackMode] = useState<boolean>(false);

  // Cột trái: Tab AI 2 Tóm tắt vs Lịch sử bệnh án gốc
  const [leftTab, setLeftTab] = useState<'AI_SUMMARY' | 'RAW_HISTORY'>('AI_SUMMARY');
  const [aiSummary, setAiSummary] = useState<MedicalRecordSummaryResponse | null>(null);
  const [aiLoading, setAiLoading] = useState<boolean>(false);
  const [aiError, setAiError] = useState<string | null>(null);

  // Cột phải: Form EMR & Đơn thuốc
  const [chiefComplaint, setChiefComplaint] = useState<string>('');
  const [vitals, setVitals] = useState<VitalSignsForm>({ ...EMPTY_VITALS });
  const [diagnosis, setDiagnosis] = useState<string>('');
  const [icd10Code, setIcd10Code] = useState<string>('');
  const [labResults, setLabResults] = useState<string>('');
  const [doctorNotes, setDoctorNotes] = useState<string>('');
  const [followUpDate, setFollowUpDate] = useState<string>('');
  const [prescriptions, setPrescriptions] = useState<PrescriptionDraftItem[]>([]);

  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [emrFeedback, setEmrFeedback] = useState<string | null>(null);
  const [emrError, setEmrError] = useState<string | null>(null);
  const [savingEmr, setSavingEmr] = useState<boolean>(false);
  const [completingVisit, setCompletingVisit] = useState<boolean>(false);

  // Ghi chú bổ sung Addendum khi đã khóa sau 24 giờ (BR-17)
  const [addendumDraft, setAddendumDraft] = useState<string>('');
  const [addendumError, setAddendumError] = useState<string | null>(null);
  const [savingAddendum, setSavingAddendum] = useState<boolean>(false);

  // Modal Xem & In phiếu khám + đơn thuốc (@media print)
  const [printModalOpen, setPrintModalOpen] = useState<boolean>(false);

  // Tải danh sách ca khám khi ở màn hình chọn nhanh /doctor/emr
  useEffect(() => {
    if (parsedAppointmentId !== null) return;

    let cancelled = false;
    async function fetchDoctorQueue() {
      setQueueLoading(true);
      setQueueError(null);
      try {
        const res = await doctorApi.getAppointments();
        if (!cancelled) {
          setQueueList(res.data);
          setIsFallbackMode(res.isFallback);
        }
      } catch (error) {
        if (!cancelled) {
          setQueueError(normalizeApiError(error).message);
        }
      } finally {
        if (!cancelled) {
          setQueueLoading(false);
        }
      }
    }

    void fetchDoctorQueue();
    return () => {
      cancelled = true;
    };
  }, [parsedAppointmentId]);

  const loadAiSummary = useCallback(async (apptId: number, forceRefresh = false) => {
    setAiLoading(true);
    setAiError(null);
    try {
      const res = await aiApi.summarizeMedicalRecord(apptId, forceRefresh);
      setAiSummary(res.data);
    } catch (error) {
      const normalized = normalizeApiError(error);
      setAiError(normalized.message);
      // Theo SRS Mục 4.3 & FR-AI2-01 E2: khi AI lỗi/timeout, hiển thị cảnh báo nhẹ và tự động mở đối chiếu hồ sơ bệnh án gốc
    } finally {
      setAiLoading(false);
    }
  }, []);

  // Tải chi tiết ca khám, EMR hiện tại, Lịch sử bệnh án gốc và AI 2 Summary khi có :appointmentId
  useEffect(() => {
    if (parsedAppointmentId === null || Number.isNaN(parsedAppointmentId)) return;

    let cancelled = false;
    async function loadConsultationWorkspace(apptId: number) {
      setPageLoading(true);
      setPageError(null);
      setEmrFeedback(null);
      setEmrError(null);
      setFieldErrors({});
      setAddendumDraft('');
      setAddendumError(null);
      setLeftTab('AI_SUMMARY');

      try {
        const [apptRes, recordRes] = await Promise.all([
          doctorApi.getAppointmentDetail(apptId),
          doctorApi.getMedicalRecordByAppointment(apptId),
        ]);

        if (cancelled) return;

        const apptData = apptRes.data;
        const recordData = recordRes.data;

        setAppointment(apptData);
        setMedicalRecord(recordData);
        setIsFallbackMode(apptRes.isFallback || recordRes.isFallback);

        if (recordData) {
          setChiefComplaint(recordData.chiefComplaint);
          setVitals(parseVitalSigns(recordData.vitalSigns));
          setDiagnosis(recordData.diagnosis);
          setIcd10Code(recordData.icd10Code ?? '');
          setLabResults(recordData.labResults ?? '');
          setDoctorNotes(recordData.doctorNotes ?? '');
          setFollowUpDate(recordData.followUpDate ?? '');
          setPrescriptions(
            recordData.prescriptions.map((rx) => ({
              medicineName: rx.medicineName,
              dosage: rx.dosage,
              frequency: rx.frequency,
              durationDays: rx.durationDays,
              instructions: rx.instructions ?? '',
            })),
          );
        } else {
          setChiefComplaint(apptData.symptoms ?? '');
          setVitals({ ...EMPTY_VITALS });
          setDiagnosis('');
          setIcd10Code('');
          setLabResults('');
          setDoctorNotes('');
          setFollowUpDate('');
          setPrescriptions([]);
        }

        // Tải lịch sử bệnh án gốc của bệnh nhân (FR-EMR-02)
        const historyRes = await doctorApi.getPatientMedicalHistory(apptData.patient.id);
        if (!cancelled) {
          setHistoryRecords(historyRes.data);
          setPageLoading(false);
        }

        // Kích hoạt AI 2 bất đồng bộ không chặn form khám bệnh (NFR-09, BR-23)
        if (
          !cancelled &&
          (apptData.status === 'CONFIRMED' ||
            apptData.status === 'CHECKED_IN' ||
            apptData.status === 'COMPLETED')
        ) {
          void loadAiSummary(apptId, false);
        }
      } catch (error) {
        if (!cancelled) {
          setPageError(normalizeApiError(error).message);
          setPageLoading(false);
        }
      }
    }

    void loadConsultationWorkspace(parsedAppointmentId);
    return () => {
      cancelled = true;
    };
  }, [parsedAppointmentId, loadAiSummary]);

  const combinedAllergyText = useMemo(() => {
    const parts: string[] = [];
    if (appointment?.patient.allergies) parts.push(appointment.patient.allergies);
    if (aiSummary?.allergies?.length) parts.push(aiSummary.allergies.join(', '));
    return parts.join('; ');
  }, [appointment?.patient.allergies, aiSummary?.allergies]);

  const isLockedAfter24h = Boolean(
    appointment?.isLockedAfter24h || medicalRecord?.isLockedAfter24h,
  );
  const isEditableEmr =
    Boolean(appointment) &&
    (appointment?.status === 'CHECKED_IN' || appointment?.status === 'COMPLETED') &&
    !isLockedAfter24h;

  function addPrescriptionRow() {
    setPrescriptions((prev) => [
      ...prev,
      {
        medicineName: '',
        dosage: '',
        frequency: '',
        durationDays: 7,
        instructions: '',
      },
    ]);
  }

  function removePrescriptionRow(index: number) {
    setPrescriptions((prev) => prev.filter((_, idx) => idx !== index));
  }

  function updatePrescriptionField<K extends keyof PrescriptionDraftItem>(
    index: number,
    field: K,
    value: PrescriptionDraftItem[K],
  ) {
    setPrescriptions((prev) =>
      prev.map((row, idx) => (idx === index ? { ...row, [field]: value } : row)),
    );
  }

  function buildEmrPayload(): SaveMedicalRecordRequest {
    return {
      chiefComplaint,
      vitalSigns: serializeVitalSigns(vitals) || undefined,
      diagnosis,
      icd10Code: icd10Code.trim() || undefined,
      labResults: labResults.trim() || undefined,
      doctorNotes: doctorNotes.trim() || undefined,
      followUpDate: followUpDate.trim() || undefined,
      prescriptions,
    };
  }

  async function handleSaveEmr(event: FormEvent): Promise<DoctorMedicalRecord | null> {
    event.preventDefault();
    if (!appointment) return null;

    setEmrError(null);
    setEmrFeedback(null);

    const payload = buildEmrPayload();
    const errors = validateMedicalRecordForm(payload, appointment.slotDate);
    if (Object.keys(errors).length > 0) {
      setFieldErrors(errors);
      return null;
    }
    setFieldErrors({});

    setSavingEmr(true);
    try {
      const res = await doctorApi.saveMedicalRecord(
        appointment.id,
        payload,
        Boolean(medicalRecord),
      );
      setMedicalRecord(res.data);
      setAppointment((prev) => (prev ? { ...prev, hasMedicalRecord: true } : prev));
      setHistoryRecords((prev) => {
        const withoutCurrent = prev.filter((item) => item.id !== res.data.id);
        return [res.data, ...withoutCurrent];
      });
      setEmrFeedback(
        'Đã lưu hồ sơ bệnh án và đơn thuốc thành công. Bộ nhớ đệm Tóm tắt AI đã được làm mới.',
      );
      return res.data;
    } catch (error) {
      const normalized = normalizeApiError(error);
      setEmrError(normalized.message);
      if (Object.keys(normalized.fieldErrors).length > 0) {
        setFieldErrors(normalized.fieldErrors);
      }
      return null;
    } finally {
      setSavingEmr(false);
    }
  }

  const isAiEligibleStatus =
    appointment?.status === 'CONFIRMED' ||
    appointment?.status === 'CHECKED_IN' ||
    appointment?.status === 'COMPLETED';

  const hasUnsavedEmrChanges = useMemo(() => {
    if (!medicalRecord) return true;
    const currentVitals = serializeVitalSigns(vitals);
    const savedVitals = medicalRecord.vitalSigns ?? '';
    if (
      chiefComplaint.trim() !== (medicalRecord.chiefComplaint ?? '').trim() ||
      currentVitals !== savedVitals ||
      diagnosis.trim() !== (medicalRecord.diagnosis ?? '').trim() ||
      icd10Code.trim() !== (medicalRecord.icd10Code ?? '').trim() ||
      labResults.trim() !== (medicalRecord.labResults ?? '').trim() ||
      doctorNotes.trim() !== (medicalRecord.doctorNotes ?? '').trim() ||
      followUpDate.trim() !== (medicalRecord.followUpDate ?? '').trim()
    ) {
      return true;
    }
    if (prescriptions.length !== medicalRecord.prescriptions.length) {
      return true;
    }
    return prescriptions.some((item, idx) => {
      const saved = medicalRecord.prescriptions[idx];
      return (
        item.medicineName.trim() !== (saved.medicineName ?? '').trim() ||
        item.dosage.trim() !== (saved.dosage ?? '').trim() ||
        item.frequency.trim() !== (saved.frequency ?? '').trim() ||
        Number(item.durationDays) !== Number(saved.durationDays) ||
        (item.instructions ?? '').trim() !== (saved.instructions ?? '').trim()
      );
    });
  }, [
    medicalRecord,
    chiefComplaint,
    vitals,
    diagnosis,
    icd10Code,
    labResults,
    doctorNotes,
    followUpDate,
    prescriptions,
  ]);

  async function handleCompleteConsultation() {
    if (!appointment) return;

    setEmrError(null);
    setEmrFeedback(null);

    // Kiểm tra bắt buộc đã có hồ sơ bệnh án trước khi hoàn thành (FR-APT-03 E1)
    // Nếu bác sĩ vừa chỉnh sửa chưa bấm Lưu, tự động lưu PUT trước khi hoàn thành để tránh mất dữ liệu
    if (!medicalRecord || hasUnsavedEmrChanges) {
      const payload = buildEmrPayload();
      const errors = validateMedicalRecordForm(payload, appointment.slotDate);
      if (Object.keys(errors).length > 0) {
        setFieldErrors(errors);
        setEmrError(
          'Vui lòng nhập đầy đủ Chẩn đoán và Lưu hồ sơ bệnh án trước khi hoàn thành buổi khám (FR-APT-03 E1).',
        );
        return;
      }

      setSavingEmr(true);
      try {
        const saved = await doctorApi.saveMedicalRecord(
          appointment.id,
          payload,
          Boolean(medicalRecord),
        );
        setMedicalRecord(saved.data);
      } catch (error) {
        setEmrError(normalizeApiError(error).message);
        setSavingEmr(false);
        return;
      }
      setSavingEmr(false);
    }

    setCompletingVisit(true);
    try {
      const res = await doctorApi.completeAppointment(appointment.id);
      setAppointment(res.data);
      setEmrFeedback(
        'Buổi khám đã chuyển sang trạng thái Hoàn thành khám (COMPLETED). Bệnh nhân đã có thể xem bệnh án & đơn thuốc.',
      );
    } catch (error) {
      setEmrError(normalizeApiError(error).message);
    } finally {
      setCompletingVisit(false);
    }
  }

  async function handleAppendAddendum(event: FormEvent) {
    event.preventDefault();
    if (!appointment) return;

    setAddendumError(null);
    setEmrFeedback(null);

    const validationMsg = validateAddendumForm(addendumDraft);
    if (validationMsg) {
      setAddendumError(validationMsg);
      return;
    }

    setSavingAddendum(true);
    try {
      const res = await doctorApi.appendAddendum(appointment.id, {
        addendumNotes: addendumDraft.trim(),
      });
      setMedicalRecord(res.data);
      setAddendumDraft('');
      setEmrFeedback('Đã lưu ghi chú bổ sung (Addendum) vào hồ sơ bệnh án theo quy tắc BR-17.');
    } catch (error) {
      setAddendumError(normalizeApiError(error).message);
    } finally {
      setSavingAddendum(false);
    }
  }

  // Giao diện /doctor/emr khi chưa chọn cụ thể :appointmentId
  if (parsedAppointmentId === null) {
    return (
      <div className="appointments-stack">
        <section className="card rc-hero-card">
          <div className="rc-hero-top">
            <div>
              <span className="badge badge-info">SCR-09 • Hồ sơ lâm sàng & Trợ lý AI 2</span>
              <h1 className="rc-page-title">Hồ sơ Bệnh án điện tử &amp; Tóm tắt AI</h1>
              <p className="rc-page-subtitle">
                Chọn một ca khám bên dưới để xem thẻ <strong>Tóm tắt bệnh án bằng AI</strong> (nổi bật
                cảnh báo dị ứng, thuốc đang dùng), đối chiếu lịch sử khám gốc, kê đơn thuốc và in phiếu
                khám.
              </p>
            </div>
            <Link to="/doctor/schedule" className="btn btn-secondary">
              <ArrowLeft size={16} />
              <span>Về Lịch khám Bác sĩ (SCR-08)</span>
            </Link>
          </div>

          {isFallbackMode && (
            <AlertBanner variant="info">
              Đang hiển thị danh sách ca khám mẫu khớp dữ liệu seed V4 để Bác sĩ thao tác nhanh
              SCR-09.
            </AlertBanner>
          )}
          {queueError && <AlertBanner variant="error">{queueError}</AlertBanner>}
        </section>

        <section className="card">
          {queueLoading ? (
            <p>Đang tải danh sách ca khám của Bác sĩ...</p>
          ) : queueList.length === 0 ? (
            <div className="empty-state-box">
              <FileText size={36} aria-hidden="true" />
              <h3>Chưa có ca khám nào để mở hồ sơ EMR</h3>
              <p>Khi Lễ tân Check-in bệnh nhân tại quầy, ca khám sẽ xuất hiện ngay tại đây.</p>
            </div>
          ) : (
            <div className="dr-emr-picker-list">
              {queueList.map((item) => (
                <div key={item.id} className="dr-emr-picker-item">
                  <div className="dr-emr-picker-info">
                    <div className="rc-code-line">
                      {typeof item.queueNumber === 'number' && (
                        <span className="rc-queue-pill">STT #{item.queueNumber}</span>
                      )}
                      <strong>{item.patient.fullName}</strong>
                      <span className="badge badge-neutral">{item.patient.patientCode}</span>
                      <span className={`appt-badge status-${item.status.toLowerCase()}`}>
                        {APPOINTMENT_STATUS_LABELS[item.status]}
                      </span>
                    </div>
                    <span className="rc-patient-sub">
                      Mã hẹn: <strong>{item.appointmentCode}</strong> • {formatDateVN(item.slotDate)} (
                      {formatSlotTime(item.startTime)} – {formatSlotTime(item.endTime)}) • Phòng{' '}
                      {item.roomNumber}
                    </span>
                    {hasNotableAllergy(item.patient.allergies) && (
                      <span className="dr-allergy-pill">
                        <AlertTriangle size={12} /> Dị ứng: {item.patient.allergies}
                      </span>
                    )}
                  </div>
                  <button
                    type="button"
                    className="btn btn-primary rc-btn-sm"
                    onClick={() => navigate(`/doctor/emr/${item.id}`)}
                  >
                    <Stethoscope size={15} />
                    <span>
                      {item.status === 'CHECKED_IN' ? 'Vào khám & Lập EMR' : 'Mở Bệnh án & AI'}
                    </span>
                  </button>
                </div>
              ))}
            </div>
          )}
        </section>
      </div>
    );
  }

  return (
    <div className="appointments-stack">
      <div className={printModalOpen ? 'no-print appointments-stack' : 'appointments-stack'}>
      <section className="card rc-hero-card">
        <div className="rc-hero-top">
          <div>
            <span className="badge badge-info">SCR-09 • Bệnh án điện tử &amp; AI 2 Tóm tắt hồ sơ</span>
            <h1 className="rc-page-title">Khám lâm sàng &amp; Hồ sơ Bệnh án điện tử</h1>
            {appointment && (
              <p className="rc-page-subtitle">
                Mã ca khám: <strong>{appointment.appointmentCode}</strong> • Ngày{' '}
                <strong>{formatDateVN(appointment.slotDate)}</strong> (
                {formatSlotTime(appointment.startTime)} – {formatSlotTime(appointment.endTime)}) •
                Phòng <strong>{appointment.roomNumber}</strong> • Chuyên khoa{' '}
                <strong>{appointment.specialtyName}</strong>
              </p>
            )}
          </div>

          <div className="rc-hero-actions">
            <Link to="/doctor/schedule" className="btn btn-secondary">
              <ArrowLeft size={16} />
              <span>Quay lại Lịch khám</span>
            </Link>
            {(medicalRecord || diagnosis.trim()) && (
              <button
                type="button"
                className="btn btn-secondary"
                onClick={() => setPrintModalOpen(true)}
              >
                <Printer size={16} />
                <span>Xem &amp; In Đơn thuốc</span>
              </button>
            )}
          </div>
        </div>

        {isFallbackMode && (
          <AlertBanner variant="info">
            Chế độ xem trước cục bộ: dữ liệu bệnh án và tóm tắt AI được xử lý trong bộ nhớ phiên
            (không lưu localStorage theo NFR-06).
          </AlertBanner>
        )}
        {pageError && (
          <AlertBanner variant="error" title="Lỗi tải ca khám">
            {pageError}
          </AlertBanner>
        )}
        {emrFeedback && <AlertBanner variant="success">{emrFeedback}</AlertBanner>}
        {emrError && <AlertBanner variant="error">{emrError}</AlertBanner>}
      </section>

      {pageLoading ? (
        <section className="card">
          <p>Đang tải hồ sơ bệnh nhân và dữ liệu buổi khám...</p>
        </section>
      ) : !appointment ? (
        <section className="card">
          <div className="empty-state-box">
            <AlertTriangle size={36} />
            <h3>Không tìm thấy thông tin buổi khám</h3>
            <Link to="/doctor/schedule" className="btn btn-primary">
              Về Lịch khám Bác sĩ
            </Link>
          </div>
        </section>
      ) : (
        <div className="dr-emr-two-columns">
          {/* ==================== CỘT TRÁI (40%): BỆNH NHÂN + TÓM TẮT AI 2 + LỊCH SỬ BỆNH ÁN GỐC ==================== */}
          <div className="dr-emr-left-col">
            <section className="card dr-patient-overview-card" aria-label="Thông tin hành chính và nền bệnh nhân">
              <div className="dr-patient-card-head">
                <div>
                  <div className="rc-code-line">
                    {typeof appointment.queueNumber === 'number' && (
                      <span className="rc-queue-pill">
                        <UserCheck size={13} style={{ marginRight: 4 }} />
                        STT #{appointment.queueNumber}
                      </span>
                    )}
                    <span className={`appt-badge status-${appointment.status.toLowerCase()}`}>
                      {APPOINTMENT_STATUS_LABELS[appointment.status]}
                    </span>
                  </div>
                  <h2 className="dr-patient-fullname">{appointment.patient.fullName}</h2>
                  <p className="rc-patient-sub">
                    Mã BN: <strong>{appointment.patient.patientCode}</strong> •{' '}
                    {getGenderLabel(appointment.patient.gender)}
                    {appointment.patient.age ? ` • ${appointment.patient.age} tuổi` : ''} • Nhóm máu:{' '}
                    <strong>{appointment.patient.bloodType || 'UNKNOWN'}</strong>
                  </p>
                </div>
              </div>

              {hasNotableAllergy(appointment.patient.allergies) ? (
                <div className="dr-declared-allergy-banner" role="alert">
                  <AlertOctagon size={18} aria-hidden="true" />
                  <div>
                    <strong>CẢNH BÁO DỊ ỨNG KHAI BÁO:</strong>
                    <p>{appointment.patient.allergies}</p>
                  </div>
                </div>
              ) : (
                <div className="dr-no-allergy-strip">
                  <CheckCircle2 size={15} />
                  <span>Tiền sử dị ứng khai báo: Chưa ghi nhận dị ứng thuốc</span>
                </div>
              )}

              <div className="dr-patient-baseline-grid">
                <div>
                  <span className="dr-meta-label">Bệnh lý nền khai báo</span>
                  <p className="dr-meta-val">
                    {appointment.patient.chronicConditions?.trim() || 'Chưa ghi nhận bệnh lý nền'}
                  </p>
                </div>
                <div>
                  <span className="dr-meta-label">Triệu chứng / Lý do đặt khám</span>
                  <p className="dr-meta-val">
                    {appointment.symptoms?.trim() || 'Không có ghi chú triệu chứng ban đầu'}
                  </p>
                </div>
              </div>
            </section>

            <section className="card dr-ai-history-card">
              <div className="rc-workspace-tabs" role="tablist" aria-label="Chuyển đổi Tóm tắt AI và Bệnh án gốc">
                <button
                  type="button"
                  role="tab"
                  aria-selected={leftTab === 'AI_SUMMARY'}
                  className={`appointments-tab-btn ${leftTab === 'AI_SUMMARY' ? 'is-active' : ''}`}
                  onClick={() => setLeftTab('AI_SUMMARY')}
                >
                  <Sparkles size={15} />
                  <span>Tóm tắt bệnh án AI</span>
                </button>
                <button
                  type="button"
                  role="tab"
                  aria-selected={leftTab === 'RAW_HISTORY'}
                  className={`appointments-tab-btn ${leftTab === 'RAW_HISTORY' ? 'is-active' : ''}`}
                  onClick={() => setLeftTab('RAW_HISTORY')}
                >
                  <History size={15} />
                  <span>Lịch sử bệnh án gốc ({historyRecords.length})</span>
                </button>
              </div>

              {leftTab === 'AI_SUMMARY' && (
                <div className="dr-ai-summary-panel">
                  <div className="dr-ai-toolbar">
                    <div className="dr-ai-badges">
                      {aiSummary && (
                        <>
                          <span className="badge badge-info">
                            {aiSummary.fromCache ? 'Từ bộ nhớ đệm (Cache)' : 'Tổng hợp mới'}
                          </span>
                          <span className="badge badge-neutral">
                            Nguồn: {aiSummary.sourceRecordCount} hồ sơ cũ
                          </span>
                        </>
                      )}
                    </div>
                    <button
                      type="button"
                      className="btn btn-secondary rc-btn-sm"
                      onClick={() => void loadAiSummary(appointment.id, true)}
                      disabled={aiLoading || !isAiEligibleStatus}
                    >
                      <RefreshCw size={14} />
                      <span>{aiLoading ? 'Đang tóm tắt...' : 'Tạo lại tóm tắt'}</span>
                    </button>
                  </div>

                  {aiLoading && !aiSummary && (
                    <div className="dr-ai-loading-box">
                      <p>
                        Đang ẩn danh hóa PII (BR-21) và tổng hợp lịch sử bệnh án bằng Trợ lý AI...
                      </p>
                    </div>
                  )}

                  {aiError && (
                    <div className="dr-ai-fallback-box" role="alert">
                      <div className="dr-ai-fallback-head">
                        <AlertTriangle size={18} />
                        <div>
                          <strong>Không thể tạo tóm tắt AI lúc này</strong>
                          <p>{aiError}</p>
                        </div>
                      </div>
                      <p className="dr-ai-fallback-hint">
                        Hệ thống đã tự động hiển thị danh sách <strong>Hồ sơ bệnh án gốc</strong> ngay
                        bên dưới để Bác sĩ đối chiếu trực tiếp, đảm bảo không gián đoạn ca khám (100%
                        Graceful Degradation).
                      </p>
                    </div>
                  )}

                  {aiSummary && !aiError && (
                    <div className="dr-ai-sections">
                      {/* Cảnh báo Dị ứng màu đỏ nổi bật ở trên cùng (SCR-09) */}
                      <div
                        data-testid="ai-allergy-alert-box"
                        className={
                          aiSummary.allergies.length > 0
                            ? 'dr-ai-allergy-red-card'
                            : 'dr-no-allergy-strip'
                        }
                      >
                        <div className="dr-ai-block-title">
                          <ShieldAlert size={16} />
                          <strong>
                            {aiSummary.allergies.length > 0
                              ? 'Cảnh báo Dị ứng ghi nhận trong hồ sơ'
                              : 'Không ghi nhận tiền sử dị ứng trong dữ liệu tóm tắt'}
                          </strong>
                        </div>
                        {aiSummary.allergies.length > 0 && (
                          <ul className="dr-ai-tag-list">
                            {aiSummary.allergies.map((item, idx) => (
                              <li key={idx} className="dr-allergy-chip-red">
                                {item}
                              </li>
                            ))}
                          </ul>
                        )}
                      </div>

                      <div className="dr-ai-info-block">
                        <h4>Tổng quan lâm sàng (Đã ẩn danh PII — BR-21)</h4>
                        <p>{aiSummary.patientOverview}</p>
                      </div>

                      <div className="dr-ai-info-block">
                        <h4>Bệnh lý nền mạn tính</h4>
                        {aiSummary.chronicConditions.length === 0 ? (
                          <p className="rc-slot-date">Chưa ghi nhận bệnh lý nền mạn tính.</p>
                        ) : (
                          <ul className="dr-ai-bullet-list">
                            {aiSummary.chronicConditions.map((cond, idx) => (
                              <li key={idx}>{cond}</li>
                            ))}
                          </ul>
                        )}
                      </div>

                      <div className="dr-ai-info-block">
                        <h4>
                          <Pill size={14} style={{ marginRight: 5, verticalAlign: 'middle' }} />
                          Thuốc đang / vừa sử dụng gần đây
                        </h4>
                        {aiSummary.recentMedications.length === 0 ? (
                          <p className="rc-slot-date">Chưa có đơn thuốc nào trong các lần khám trước.</p>
                        ) : (
                          <ul className="dr-ai-med-list">
                            {aiSummary.recentMedications.map((med, idx) => (
                              <li key={idx}>
                                <strong>{med.medicineName}</strong>
                                <span>
                                  {med.dosage} • Kê ngày {formatDateVN(med.prescribedDate)}
                                </span>
                              </li>
                            ))}
                          </ul>
                        )}
                      </div>

                      <div className="dr-ai-info-block">
                        <h4>Chẩn đoán các lần khám gần nhất</h4>
                        {aiSummary.recentDiagnoses.length === 0 ? (
                          <p className="rc-slot-date">Chưa có lịch sử chẩn đoán trước đó.</p>
                        ) : (
                          <ul className="dr-ai-med-list">
                            {aiSummary.recentDiagnoses.map((diag, idx) => (
                              <li key={idx}>
                                <strong>{diag.diagnosis}</strong>
                                <span>
                                  {diag.specialty} • Ngày {formatDateVN(diag.visitDate)}
                                </span>
                              </li>
                            ))}
                          </ul>
                        )}
                      </div>

                      {aiSummary.clinicalNotes.length > 0 && (
                        <div className="dr-ai-info-block dr-ai-notes-highlight">
                          <h4>Lưu ý lâm sàng cho buổi khám hôm nay</h4>
                          <ul className="dr-ai-bullet-list">
                            {aiSummary.clinicalNotes.map((note, idx) => (
                              <li key={idx}>{note}</li>
                            ))}
                          </ul>
                        </div>
                      )}

                      {/* Khung Disclaimer bắt buộc cố định — tuyệt đối không có nút đóng/ẩn */}
                      <div className="ai-disclaimer-box" data-testid="ai2-mandatory-disclaimer">
                        <AlertTriangle size={18} className="ai-disclaimer-icon" aria-hidden="true" />
                        <div>
                          <p className="ai-disclaimer-title">Lưu ý đối chiếu chuyên môn bắt buộc</p>
                          <p className="ai-disclaimer-text">
                            {aiSummary.disclaimer || MANDATORY_RECORD_SUMMARY_DISCLAIMER}
                          </p>
                        </div>
                      </div>
                    </div>
                  )}
                </div>
              )}

              {(leftTab === 'RAW_HISTORY' || Boolean(aiError)) && (
                <div className="dr-raw-history-panel" aria-label="Danh sách lịch sử bệnh án gốc">
                  {aiError && leftTab === 'AI_SUMMARY' && (
                    <h3 className="dr-fallback-history-heading">
                      <History size={16} /> Hồ sơ bệnh án gốc để Bác sĩ đối chiếu ngay
                    </h3>
                  )}

                  {historyRecords.length === 0 ? (
                    <div className="dr-history-empty">
                      <p>Chưa có lịch sử bệnh án tại phòng khám.</p>
                    </div>
                  ) : (
                    <div className="dr-history-timeline">
                      {historyRecords.map((rec) => (
                        <article key={rec.id} className="dr-history-item">
                          <div className="dr-history-item-head">
                            <div>
                              <strong>Ngày khám: {formatDateVN(rec.visitDate)}</strong>
                              {rec.appointmentCode && (
                                <span className="badge badge-neutral" style={{ marginLeft: 8 }}>
                                  {rec.appointmentCode}
                                </span>
                              )}
                            </div>
                            <span className="rc-slot-date">
                              {rec.specialtyName} • {rec.doctorName}
                            </span>
                          </div>

                          <p className="dr-history-diag">
                            <strong>Chẩn đoán:</strong> {rec.diagnosis}
                            {rec.icd10Code ? ` (${rec.icd10Code})` : ''}
                          </p>
                          <p className="dr-history-line">
                            <strong>Triệu chứng:</strong> {rec.chiefComplaint}
                          </p>
                          {rec.vitalSigns && (
                            <p className="dr-history-line">
                              <strong>Sinh hiệu:</strong> {rec.vitalSigns}
                            </p>
                          )}
                          {rec.labResults && (
                            <p className="dr-history-line">
                              <strong>Cận lâm sàng:</strong> {rec.labResults}
                            </p>
                          )}
                          {rec.prescriptions.length > 0 && (
                            <div className="dr-history-rx">
                              <strong>Đơn thuốc đã kê ({rec.prescriptions.length}):</strong>
                              <ul>
                                {rec.prescriptions.map((rx) => (
                                  <li key={rx.id}>
                                    {rx.medicineName} — {rx.dosage}, {rx.frequency} ({rx.durationDays}{' '}
                                    ngày)
                                  </li>
                                ))}
                              </ul>
                            </div>
                          )}
                          {rec.doctorNotes && (
                            <p className="dr-history-line">
                              <strong>Lời dặn:</strong> {rec.doctorNotes}
                            </p>
                          )}
                          {rec.addendumNotes && (
                            <p className="dr-history-addendum">
                              <strong>Ghi chú bổ sung:</strong> {rec.addendumNotes}
                            </p>
                          )}
                        </article>
                      ))}
                    </div>
                  )}
                </div>
              )}
            </section>
          </div>

          {/* ==================== CỘT PHẢI (60%): FORM HỒ SƠ BỆNH ÁN (EMR) & ĐƠN THUỐC ==================== */}
          <div className="dr-emr-right-col">
            <section className="card dr-emr-form-card">
              <div className="dr-emr-form-header">
                <div>
                  <h2 className="dr-section-heading">
                    <ClipboardList size={20} /> Biểu mẫu Hồ sơ Bệnh án &amp; Kê đơn thuốc
                  </h2>
                  <p className="rc-page-subtitle">
                    Ghi nhận triệu chứng lâm sàng, chỉ số sinh hiệu, chẩn đoán xác định và đơn thuốc
                    chi tiết cho buổi khám (FR-EMR-01).
                  </p>
                </div>
                {medicalRecord && (
                  <span className="badge badge-success">
                    Cập nhật: {formatDateTimeVN(medicalRecord.updatedAt)}
                  </span>
                )}
              </div>

              {appointment.status !== 'CHECKED_IN' && appointment.status !== 'COMPLETED' && (
                <AlertBanner
                  variant="warning"
                  title="Bệnh nhân chưa Check-in tại quầy Lễ tân (BR-14, BR-17)"
                >
                  Bác sĩ có thể xem trước Tóm tắt AI và Lịch sử bệnh án ở cột trái. Biểu mẫu lập bệnh
                  án &amp; hoàn thành khám sẽ mở ngay khi Lễ tân Check-in bệnh nhân.
                </AlertBanner>
              )}

              {isLockedAfter24h && (
                <div className="dr-locked-24h-banner" role="alert">
                  <Lock size={18} aria-hidden="true" />
                  <div>
                    <strong>Hồ sơ bệnh án đã khóa chỉnh sửa trực tiếp sau 24 giờ (BR-17)</strong>
                    <p>
                      Để đảm bảo tính toàn vẹn pháp lý &amp; y khoa, hồ sơ chính và đơn thuốc không thể
                      sửa trực tiếp sau 24 giờ kể từ khi hoàn thành. Bác sĩ có thể thêm{' '}
                      <strong>Ghi chú bổ sung (Addendum)</strong> ở cuối biểu mẫu.
                    </p>
                  </div>
                </div>
              )}

              <form onSubmit={(e) => void handleSaveEmr(e)} className="dr-emr-form" noValidate>
                <div className="form-group">
                  <label className="form-label" htmlFor="emr-chief-complaint">
                    Triệu chứng lâm sàng ghi nhận * (5–2000 ký tự)
                  </label>
                  <textarea
                    id="emr-chief-complaint"
                    rows={2}
                    className="form-input"
                    value={chiefComplaint}
                    disabled={!isEditableEmr}
                    onChange={(e) => setChiefComplaint(e.target.value)}
                    placeholder="Mô tả triệu chứng cơ năng và thực thể ghi nhận khi thăm khám..."
                  />
                  {fieldErrors.chiefComplaint && (
                    <span className="field-error">{fieldErrors.chiefComplaint}</span>
                  )}
                </div>

                <fieldset className="dr-vitals-fieldset" disabled={!isEditableEmr}>
                  <legend>
                    <Activity size={15} /> Chỉ số sinh hiệu cơ bản (Tùy chọn)
                  </legend>
                  <div className="dr-vitals-grid">
                    <div className="form-group">
                      <label className="form-label" htmlFor="vital-bp">
                        Huyết áp (mmHg)
                      </label>
                      <input
                        id="vital-bp"
                        type="text"
                        className="form-input"
                        placeholder="VD: 120/80"
                        value={vitals.bp}
                        onChange={(e) => setVitals((prev) => ({ ...prev, bp: e.target.value }))}
                      />
                    </div>
                    <div className="form-group">
                      <label className="form-label" htmlFor="vital-hr">
                        Nhịp tim (lần/phút)
                      </label>
                      <input
                        id="vital-hr"
                        type="text"
                        className="form-input"
                        placeholder="VD: 76"
                        value={vitals.hr}
                        onChange={(e) => setVitals((prev) => ({ ...prev, hr: e.target.value }))}
                      />
                    </div>
                    <div className="form-group">
                      <label className="form-label" htmlFor="vital-temp">
                        Nhiệt độ (°C)
                      </label>
                      <input
                        id="vital-temp"
                        type="text"
                        className="form-input"
                        placeholder="VD: 36.7"
                        value={vitals.temp}
                        onChange={(e) => setVitals((prev) => ({ ...prev, temp: e.target.value }))}
                      />
                    </div>
                    <div className="form-group">
                      <label className="form-label" htmlFor="vital-spo2">
                        SpO2 (%)
                      </label>
                      <input
                        id="vital-spo2"
                        type="text"
                        className="form-input"
                        placeholder="VD: 98"
                        value={vitals.spo2}
                        onChange={(e) => setVitals((prev) => ({ ...prev, spo2: e.target.value }))}
                      />
                    </div>
                    <div className="form-group">
                      <label className="form-label" htmlFor="vital-weight">
                        Cân nặng (kg)
                      </label>
                      <input
                        id="vital-weight"
                        type="text"
                        className="form-input"
                        placeholder="VD: 65"
                        value={vitals.weight}
                        onChange={(e) =>
                          setVitals((prev) => ({ ...prev, weight: e.target.value }))
                        }
                      />
                    </div>
                  </div>
                </fieldset>

                <div className="dr-diagnosis-grid">
                  <div className="form-group">
                    <label className="form-label" htmlFor="emr-diagnosis">
                      Chẩn đoán xác định * (3–1000 ký tự)
                    </label>
                    <input
                      id="emr-diagnosis"
                      type="text"
                      className="form-input"
                      placeholder="Nhập chẩn đoán lâm sàng xác định..."
                      value={diagnosis}
                      disabled={!isEditableEmr}
                      onChange={(e) => setDiagnosis(e.target.value)}
                    />
                    {fieldErrors.diagnosis && (
                      <span className="field-error">{fieldErrors.diagnosis}</span>
                    )}
                  </div>

                  <div className="form-group">
                    <label className="form-label" htmlFor="emr-icd10">
                      Mã ICD-10
                    </label>
                    <input
                      id="emr-icd10"
                      type="text"
                      className="form-input"
                      placeholder="VD: I10, J02.9"
                      value={icd10Code}
                      disabled={!isEditableEmr}
                      onChange={(e) => setIcd10Code(e.target.value)}
                    />
                    {fieldErrors.icd10Code && (
                      <span className="field-error">{fieldErrors.icd10Code}</span>
                    )}
                  </div>
                </div>

                <div className="form-group">
                  <label className="form-label" htmlFor="emr-lab-results">
                    Kết quả xét nghiệm / Cận lâm sàng (Tùy chọn)
                  </label>
                  <textarea
                    id="emr-lab-results"
                    rows={2}
                    className="form-input"
                    placeholder="Tóm tắt kết quả xét nghiệm máu, siêu âm, điện tâm đồ, X-quang..."
                    value={labResults}
                    disabled={!isEditableEmr}
                    onChange={(e) => setLabResults(e.target.value)}
                  />
                  {fieldErrors.labResults && (
                    <span className="field-error">{fieldErrors.labResults}</span>
                  )}
                </div>

                {/* Bảng động Kê đơn thuốc (Prescriptions) */}
                <div className="dr-prescription-builder">
                  <div className="dr-prescription-head">
                    <h3>
                      <Pill size={16} /> Đơn thuốc điều trị ({prescriptions.length} thuốc)
                    </h3>
                    {isEditableEmr && (
                      <button
                        type="button"
                        className="btn btn-secondary rc-btn-sm"
                        onClick={addPrescriptionRow}
                      >
                        <Plus size={14} />
                        <span>Thêm dòng thuốc</span>
                      </button>
                    )}
                  </div>

                  {prescriptions.length === 0 ? (
                    <p className="dr-rx-empty-hint">
                      Chưa kê thuốc cho buổi khám này. Nhấn &ldquo;Thêm dòng thuốc&rdquo; nếu cần chỉ
                      định đơn thuốc.
                    </p>
                  ) : (
                    <div className="dr-rx-rows">
                      {prescriptions.map((row, idx) => {
                        const rowNum = idx + 1;
                        const allergyWarning = detectMedicationAllergyWarning(
                          row.medicineName,
                          combinedAllergyText,
                        );

                        return (
                          <div key={idx} className="dr-rx-row-card">
                            <div className="dr-rx-row-top">
                              <strong>Thuốc #{rowNum}</strong>
                              {isEditableEmr && (
                                <button
                                  type="button"
                                  className="btn btn-danger-outline rc-btn-sm"
                                  aria-label={`Xóa dòng thuốc ${rowNum}`}
                                  onClick={() => removePrescriptionRow(idx)}
                                >
                                  <Trash2 size={13} />
                                  <span>Xóa</span>
                                </button>
                              )}
                            </div>

                            {allergyWarning && (
                              <div className="dr-rx-allergy-warning" role="alert">
                                <AlertOctagon size={15} />
                                <span>{allergyWarning}</span>
                              </div>
                            )}

                            <div className="dr-rx-fields-grid">
                              <div className="form-group">
                                <label className="form-label" htmlFor={`rx-name-${idx}`}>
                                  Tên thuốc &amp; Hàm lượng *
                                </label>
                                <input
                                  id={`rx-name-${idx}`}
                                  aria-label={`Tên thuốc dòng ${rowNum}`}
                                  type="text"
                                  className="form-input"
                                  placeholder="VD: Amlodipine 5mg"
                                  value={row.medicineName}
                                  disabled={!isEditableEmr}
                                  onChange={(e) =>
                                    updatePrescriptionField(idx, 'medicineName', e.target.value)
                                  }
                                />
                                {fieldErrors[`prescription_${idx}_medicineName`] && (
                                  <span className="field-error">
                                    {fieldErrors[`prescription_${idx}_medicineName`]}
                                  </span>
                                )}
                              </div>

                              <div className="form-group">
                                <label className="form-label" htmlFor={`rx-dosage-${idx}`}>
                                  Liều dùng mỗi lần *
                                </label>
                                <input
                                  id={`rx-dosage-${idx}`}
                                  aria-label={`Liều lượng dòng ${rowNum}`}
                                  type="text"
                                  className="form-input"
                                  placeholder="VD: 1 viên (5mg)"
                                  value={row.dosage}
                                  disabled={!isEditableEmr}
                                  onChange={(e) =>
                                    updatePrescriptionField(idx, 'dosage', e.target.value)
                                  }
                                />
                                {fieldErrors[`prescription_${idx}_dosage`] && (
                                  <span className="field-error">
                                    {fieldErrors[`prescription_${idx}_dosage`]}
                                  </span>
                                )}
                              </div>

                              <div className="form-group">
                                <label className="form-label" htmlFor={`rx-freq-${idx}`}>
                                  Tần suất dùng *
                                </label>
                                <input
                                  id={`rx-freq-${idx}`}
                                  aria-label={`Tần suất dòng ${rowNum}`}
                                  type="text"
                                  className="form-input"
                                  placeholder="VD: 1 lần/ngày (sáng)"
                                  value={row.frequency}
                                  disabled={!isEditableEmr}
                                  onChange={(e) =>
                                    updatePrescriptionField(idx, 'frequency', e.target.value)
                                  }
                                />
                                {fieldErrors[`prescription_${idx}_frequency`] && (
                                  <span className="field-error">
                                    {fieldErrors[`prescription_${idx}_frequency`]}
                                  </span>
                                )}
                              </div>

                              <div className="form-group">
                                <label className="form-label" htmlFor={`rx-days-${idx}`}>
                                  Số ngày (1–180) *
                                </label>
                                <input
                                  id={`rx-days-${idx}`}
                                  aria-label={`Số ngày dòng ${rowNum}`}
                                  type="number"
                                  min={1}
                                  max={180}
                                  className="form-input"
                                  value={row.durationDays}
                                  disabled={!isEditableEmr}
                                  onChange={(e) =>
                                    updatePrescriptionField(
                                      idx,
                                      'durationDays',
                                      Number(e.target.value),
                                    )
                                  }
                                />
                                {fieldErrors[`prescription_${idx}_durationDays`] && (
                                  <span className="field-error">
                                    {fieldErrors[`prescription_${idx}_durationDays`]}
                                  </span>
                                )}
                              </div>

                              <div className="form-group dr-rx-instructions-col">
                                <label className="form-label" htmlFor={`rx-inst-${idx}`}>
                                  Hướng dẫn sử dụng
                                </label>
                                <input
                                  id={`rx-inst-${idx}`}
                                  aria-label={`Hướng dẫn dòng ${rowNum}`}
                                  type="text"
                                  className="form-input"
                                  placeholder="VD: Uống sau ăn sáng, không tự ý ngưng thuốc"
                                  value={row.instructions ?? ''}
                                  disabled={!isEditableEmr}
                                  onChange={(e) =>
                                    updatePrescriptionField(idx, 'instructions', e.target.value)
                                  }
                                />
                                {fieldErrors[`prescription_${idx}_instructions`] && (
                                  <span className="field-error">
                                    {fieldErrors[`prescription_${idx}_instructions`]}
                                  </span>
                                )}
                              </div>
                            </div>
                          </div>
                        );
                      })}
                    </div>
                  )}
                </div>

                <div className="profile-two-cols">
                  <div className="form-group">
                    <label className="form-label" htmlFor="emr-doctor-notes">
                      Lời dặn bác sĩ / Ghi chú điều trị
                    </label>
                    <textarea
                      id="emr-doctor-notes"
                      rows={3}
                      className="form-input"
                      placeholder="Chế độ dinh dưỡng, sinh hoạt, dấu hiệu cần tái khám sớm..."
                      value={doctorNotes}
                      disabled={!isEditableEmr}
                      onChange={(e) => setDoctorNotes(e.target.value)}
                    />
                    {fieldErrors.doctorNotes && (
                      <span className="field-error">{fieldErrors.doctorNotes}</span>
                    )}
                  </div>

                  <div className="form-group">
                    <label className="form-label" htmlFor="emr-followup-date">
                      Ngày hẹn tái khám (phải sau ngày {formatDateVN(appointment.slotDate)})
                    </label>
                    <input
                      id="emr-followup-date"
                      type="date"
                      className="form-input"
                      value={followUpDate}
                      disabled={!isEditableEmr}
                      onChange={(e) => setFollowUpDate(e.target.value)}
                    />
                    {fieldErrors.followUpDate && (
                      <span className="field-error">{fieldErrors.followUpDate}</span>
                    )}
                  </div>
                </div>

                {isEditableEmr && (
                  <div className="dr-emr-actions">
                    <button
                      type="submit"
                      className="btn btn-secondary"
                      disabled={savingEmr || completingVisit}
                    >
                      <Save size={16} />
                      <span>{savingEmr ? 'Đang lưu...' : 'Lưu hồ sơ bệnh án'}</span>
                    </button>

                    {appointment.status === 'CHECKED_IN' && (
                      <button
                        type="button"
                        className="btn btn-primary"
                        disabled={savingEmr || completingVisit}
                        onClick={() => void handleCompleteConsultation()}
                      >
                        <CheckCircle2 size={16} />
                        <span>
                          {completingVisit ? 'Đang hoàn tất...' : 'Hoàn thành buổi khám'}
                        </span>
                      </button>
                    )}
                  </div>
                )}
              </form>

              {/* Khu vực Ghi chú bổ sung (Addendum) khi hồ sơ đã khóa sau 24 giờ (BR-17 / TC-14) */}
              {isLockedAfter24h && (
                <div className="dr-addendum-section">
                  <h3>
                    <FilePlus2 size={17} /> Ghi chú bổ sung sau 24 giờ (Addendum — BR-17)
                  </h3>

                  {medicalRecord?.addendumNotes && (
                    <div className="dr-existing-addendum">
                      <strong>Lịch sử ghi chú bổ sung đã lưu:</strong>
                      <pre>{medicalRecord.addendumNotes}</pre>
                    </div>
                  )}

                  <form onSubmit={(e) => void handleAppendAddendum(e)} className="rc-new-patient-form">
                    <div className="form-group">
                      <label className="form-label" htmlFor="emr-addendum-input">
                        Ghi chú bổ sung (Addendum) *
                      </label>
                      <textarea
                        id="emr-addendum-input"
                        rows={3}
                        className="form-input"
                        placeholder="Nhập bổ sung kết quả cận lâm sàng trả muộn hoặc đính chính chuyên môn..."
                        value={addendumDraft}
                        onChange={(e) => setAddendumDraft(e.target.value)}
                      />
                      {addendumError && <span className="field-error">{addendumError}</span>}
                    </div>

                    <div className="rc-inline-submit">
                      <button
                        type="submit"
                        className="btn btn-primary"
                        disabled={savingAddendum}
                      >
                        <FilePlus2 size={15} />
                        <span>{savingAddendum ? 'Đang lưu...' : 'Lưu ghi chú bổ sung'}</span>
                      </button>
                    </div>
                  </form>
                </div>
              )}
            </section>
          </div>
        </div>
      )}
      </div>

      {/* Modal Xem & In Phiếu khám bệnh & Đơn thuốc (A4/A5 @media print) */}
      {printModalOpen && appointment && (
        <div className="modal-backdrop printable-modal-backdrop" role="presentation">
          <div
            className="modal-card modal-card-lg printable-modal-card"
            role="dialog"
            aria-modal="true"
            aria-labelledby="dr-print-prescription-title"
          >
            <div className="modal-header no-print">
              <h2 id="dr-print-prescription-title">Phiếu khám bệnh &amp; Đơn thuốc</h2>
              <button
                type="button"
                className="btn btn-secondary rc-icon-close"
                aria-label="Đóng bản in"
                onClick={() => setPrintModalOpen(false)}
              >
                <X size={16} />
              </button>
            </div>

            <div className="print-slip-box">
              <div className="print-slip-header">
                <div>
                  <strong>PHÒNG KHÁM ĐA KHOA CABS</strong>
                  <p>Chuyên khoa: {appointment.specialtyName} • Phòng khám: {appointment.roomNumber}</p>
                  <p>PHIẾU KHÁM BỆNH &amp; ĐƠN THUỐC ĐIỀU TRỊ NGOẠI TRÚ</p>
                </div>
                <div className="print-slip-code">
                  <span>Mã lịch khám</span>
                  <strong>{appointment.appointmentCode}</strong>
                  <span>Ngày khám: {formatDateVN(appointment.slotDate)}</span>
                </div>
              </div>

              <dl className="booking-summary-grid">
                <div>
                  <dt>Họ và tên bệnh nhân</dt>
                  <dd>
                    {appointment.patient.fullName} ({appointment.patient.patientCode})
                  </dd>
                </div>
                <div>
                  <dt>Tuổi / Giới tính / Nhóm máu</dt>
                  <dd>
                    {appointment.patient.age ? `${appointment.patient.age} tuổi` : '—'} •{' '}
                    {getGenderLabel(appointment.patient.gender)} • Nhóm máu{' '}
                    {appointment.patient.bloodType || 'UNKNOWN'}
                  </dd>
                </div>
                <div className="summary-full-row">
                  <dt>Tiền sử dị ứng ghi nhận</dt>
                  <dd>{appointment.patient.allergies?.trim() || 'Không ghi nhận dị ứng thuốc'}</dd>
                </div>
                <div className="summary-full-row">
                  <dt>Triệu chứng lâm sàng &amp; Sinh hiệu</dt>
                  <dd>
                    {(isEditableEmr ? chiefComplaint : medicalRecord?.chiefComplaint) ||
                      chiefComplaint ||
                      medicalRecord?.chiefComplaint}
                    {((isEditableEmr ? serializeVitalSigns(vitals) : medicalRecord?.vitalSigns) ||
                      medicalRecord?.vitalSigns ||
                      serializeVitalSigns(vitals)) && (
                      <div style={{ fontWeight: 500, marginTop: 4 }}>
                        Sinh hiệu:{' '}
                        {(isEditableEmr
                          ? serializeVitalSigns(vitals)
                          : medicalRecord?.vitalSigns) ||
                          medicalRecord?.vitalSigns ||
                          serializeVitalSigns(vitals)}
                      </div>
                    )}
                  </dd>
                </div>
                <div className="summary-full-row">
                  <dt>Chẩn đoán xác định</dt>
                  <dd className="emr-diagnosis-text">
                    {(isEditableEmr ? diagnosis : medicalRecord?.diagnosis) ||
                      diagnosis ||
                      medicalRecord?.diagnosis}
                    {((isEditableEmr ? icd10Code : medicalRecord?.icd10Code) ||
                      icd10Code ||
                      medicalRecord?.icd10Code) &&
                      ` (ICD-10: ${
                        (isEditableEmr ? icd10Code : medicalRecord?.icd10Code) ||
                        icd10Code ||
                        medicalRecord?.icd10Code
                      })`}
                  </dd>
                </div>
                {((isEditableEmr ? labResults : medicalRecord?.labResults) ||
                  labResults ||
                  medicalRecord?.labResults) && (
                  <div className="summary-full-row">
                    <dt>Kết quả cận lâm sàng</dt>
                    <dd>
                      {(isEditableEmr ? labResults : medicalRecord?.labResults) ||
                        labResults ||
                        medicalRecord?.labResults}
                    </dd>
                  </div>
                )}
              </dl>

              <div className="emr-prescription-section">
                <h3>
                  <Pill size={16} /> Chỉ định Đơn thuốc
                </h3>
                {(isEditableEmr ? prescriptions : (medicalRecord?.prescriptions ?? prescriptions))
                  .length === 0 ? (
                  <p className="rc-slot-date">Không kê đơn thuốc trong lần khám này.</p>
                ) : (
                  <div className="table-responsive">
                    <table className="emr-prescription-table">
                      <thead>
                        <tr>
                          <th>#</th>
                          <th>Tên thuốc &amp; Hàm lượng</th>
                          <th>Liều dùng</th>
                          <th>Tần suất</th>
                          <th>Số ngày</th>
                          <th>Hướng dẫn</th>
                        </tr>
                      </thead>
                      <tbody>
                        {(isEditableEmr
                          ? prescriptions
                          : (medicalRecord?.prescriptions ?? prescriptions)
                        ).map((rx, idx) => (
                          <tr key={idx}>
                            <td>{idx + 1}</td>
                            <td>
                              <strong>{rx.medicineName}</strong>
                            </td>
                            <td>{rx.dosage}</td>
                            <td>{rx.frequency}</td>
                            <td>{rx.durationDays} ngày</td>
                            <td>{rx.instructions || 'Theo chỉ dẫn bác sĩ'}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}
              </div>

              <div className="dr-print-footer-grid">
                <div>
                  {(medicalRecord?.doctorNotes || doctorNotes) && (
                    <p>
                      <strong>Lời dặn bác sĩ:</strong> {medicalRecord?.doctorNotes || doctorNotes}
                    </p>
                  )}
                  {(medicalRecord?.followUpDate || followUpDate) && (
                    <p>
                      <Clock size={13} style={{ marginRight: 4, verticalAlign: 'middle' }} />
                      <strong>Ngày hẹn tái khám:</strong>{' '}
                      {formatDateVN(medicalRecord?.followUpDate || followUpDate)}
                    </p>
                  )}
                  {medicalRecord?.addendumNotes && (
                    <p>
                      <strong>Ghi chú bổ sung (Addendum):</strong> {medicalRecord.addendumNotes}
                    </p>
                  )}
                </div>

                <div className="dr-print-signature">
                  <span>Ngày {formatDateVN(appointment.slotDate)}</span>
                  <strong>Bác sĩ khám bệnh</strong>
                  <span className="dr-signature-name">{appointment.doctorName}</span>
                </div>
              </div>
            </div>

            <div className="modal-actions no-print">
              <button
                type="button"
                className="btn btn-secondary"
                onClick={() => setPrintModalOpen(false)}
              >
                Đóng
              </button>
              <button
                type="button"
                className="btn btn-primary"
                onClick={() => window.print()}
              >
                <Printer size={16} />
                <span>In phiếu khám &amp; Đơn thuốc (A4/A5)</span>
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
