import type { DoctorSummary, Specialty, TimeSlot } from '../types/clinic';

export const FALLBACK_SPECIALTIES: Specialty[] = [
  {
    id: 1,
    code: 'INTERNAL_MEDICINE',
    name: 'Nội Tổng quát',
    description:
      'Khám tổng quát, sốt, mệt mỏi, khám sức khỏe định kỳ và các bệnh lý nội khoa thông thường.',
    isActive: true,
  },
  {
    id: 2,
    code: 'CARDIOLOGY',
    name: 'Nội Tim mạch',
    description:
      'Thăm khám tăng huyết áp, đau tức ngực, hồi hộp, rối loạn nhịp tim và bệnh lý mạch vành.',
    isActive: true,
  },
  {
    id: 3,
    code: 'GASTROENTEROLOGY',
    name: 'Nội Tiêu hóa',
    description:
      'Thăm khám đau thượng vị, trào ngược dạ dày, ợ chua, rối loạn tiêu hóa và bệnh lý gan mật.',
    isActive: true,
  },
  {
    id: 4,
    code: 'ENT',
    name: 'Tai Mũi Họng',
    description:
      'Thăm khám viêm họng, viêm xoang, nghẹt mũi, ù tai, đau tai và các bệnh lý đường hô hấp trên.',
    isActive: true,
  },
  {
    id: 5,
    code: 'DERMATOLOGY',
    name: 'Da liễu',
    description:
      'Thăm khám dị ứng da, mề đay, viêm da cơ địa, mụn trứng cá, nấm da và bệnh lý tóc/móng.',
    isActive: true,
  },
  {
    id: 6,
    code: 'PEDIATRICS',
    name: 'Nhi khoa',
    description:
      'Thăm khám và theo dõi sức khỏe cho trẻ em dưới 16 tuổi: sốt, ho, tiêu hóa, dinh dưỡng.',
    isActive: true,
  },
  {
    id: 7,
    code: 'ORTHOPEDICS',
    name: 'Cơ Xương Khớp',
    description:
      'Thăm khám đau lưng, đau khớp gối, thoái hóa khớp, đau cổ vai gáy và chấn thương phần mềm.',
    isActive: true,
  },
  {
    id: 8,
    code: 'OPHTHALMOLOGY',
    name: 'Mắt',
    description:
      'Thăm khám đau mắt đỏ, mờ mắt, khô mắt, tật khúc xạ và các bệnh lý nhãn khoa.',
    isActive: true,
  },
];

export const FALLBACK_DOCTORS: DoctorSummary[] = [
  {
    id: 1,
    fullName: 'Nguyễn Văn An',
    title: 'BS.CKII',
    specialtyId: 1,
    specialtyCode: 'INTERNAL_MEDICINE',
    specialtyName: 'Nội Tổng quát',
    licenseNumber: 'CCHN-HN-00101',
    yearsOfExperience: 15,
    consultationFee: 250000,
    roomNumber: 'P.101',
    bio: 'Chuyên gia Nội Tổng quát, khám sức khỏe định kỳ và quản lý bệnh lý mạn tính như tăng huyết áp, đái tháo đường.',
    status: 'ACTIVE',
    availableSlotsCount: 6,
  },
  {
    id: 2,
    fullName: 'Trần Thị Bình',
    title: 'ThS.BS',
    specialtyId: 2,
    specialtyCode: 'CARDIOLOGY',
    specialtyName: 'Nội Tim mạch',
    licenseNumber: 'CCHN-HN-00102',
    yearsOfExperience: 12,
    consultationFee: 350000,
    roomNumber: 'P.201',
    bio: 'Chuyên sâu Nội Tim mạch: tăng huyết áp, rối loạn nhịp tim, siêu âm tim và tư vấn phòng ngừa bệnh lý mạch vành.',
    status: 'ACTIVE',
    availableSlotsCount: 5,
  },
  {
    id: 3,
    fullName: 'Lê Minh Cường',
    title: 'BS.CKI',
    specialtyId: 4,
    specialtyCode: 'ENT',
    specialtyName: 'Tai Mũi Họng',
    licenseNumber: 'CCHN-HN-00103',
    yearsOfExperience: 9,
    consultationFee: 280000,
    roomNumber: 'P.105',
    bio: 'Khám và điều trị viêm xoang, viêm họng mạn tính, nội soi Tai Mũi Họng và các bệnh lý đường hô hấp trên.',
    status: 'ACTIVE',
    availableSlotsCount: 4,
  },
  {
    id: 4,
    fullName: 'Phạm Thu Dung',
    title: 'BS.CKI',
    specialtyId: 5,
    specialtyCode: 'DERMATOLOGY',
    specialtyName: 'Da liễu',
    licenseNumber: 'CCHN-HN-00104',
    yearsOfExperience: 8,
    consultationFee: 300000,
    roomNumber: 'P.204',
    bio: 'Điều trị viêm da cơ địa, dị ứng da, mề đay, mụn trứng cá và tư vấn chăm sóc da liễu chuyên sâu.',
    status: 'ACTIVE',
    availableSlotsCount: 6,
  },
];

const DEFAULT_SLOT_TEMPLATE: Array<{ start: string; end: string }> = [
  { start: '08:00', end: '08:30' },
  { start: '08:30', end: '09:00' },
  { start: '09:00', end: '09:30' },
  { start: '09:30', end: '10:00' },
  { start: '10:00', end: '10:30' },
  { start: '10:30', end: '11:00' },
  { start: '14:00', end: '14:30' },
  { start: '14:30', end: '15:00' },
  { start: '15:00', end: '15:30' },
  { start: '15:30', end: '16:00' },
];

export function buildFallbackSlots(doctorId: number, date: string): TimeSlot[] {
  const parsed = new Date(`${date}T00:00:00+07:00`);
  if (Number.isNaN(parsed.getTime())) return [];

  // Chủ nhật phòng khám nghỉ để test trạng thái empty tự nhiên
  if (parsed.getUTCDay() === 6 && parsed.getUTCHours() >= 17) {
    // 00:00 +07:00 ngày Chủ nhật là 17:00 UTC thứ 7
    return [];
  }

  return DEFAULT_SLOT_TEMPLATE.map((item, idx) => {
    const slotId = doctorId * 1000 + idx + 1;
    // Giả lập 1 số khung giờ FULL và BLOCKED để thể hiện rõ 3 màu trạng thái
    const isFull = (doctorId === 2 && idx === 0) || (doctorId === 1 && idx === 2) || idx === 6;
    const isBlocked = (doctorId === 3 && idx === 4) || (doctorId === 2 && idx === 7);

    const status = isBlocked ? 'BLOCKED' : isFull ? 'FULL' : 'AVAILABLE';

    return {
      id: slotId,
      doctorId,
      slotDate: date,
      startTime: item.start,
      endTime: item.end,
      maxPatients: 1,
      bookedCount: status === 'FULL' ? 1 : 0,
      status,
    };
  });
}
