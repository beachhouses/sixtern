package com.example.sixtern

import com.example.sixtern.data.model.Company
import com.example.sixtern.data.model.DailyLogbookStatus
import com.example.sixtern.data.model.Evaluation
import com.example.sixtern.data.model.SixternUser
import com.example.sixtern.data.model.WorkDaySchedule
import com.example.sixtern.data.model.activeDays
import com.example.sixtern.data.model.attendancePercentage
import com.example.sixtern.data.model.competencyPercentOrNull
import com.example.sixtern.data.model.countWorkdays
import com.example.sixtern.data.model.gradeOf
import com.example.sixtern.data.model.mentorGradeOf
import com.example.sixtern.data.model.predicateOf
import com.example.sixtern.data.model.prodiApprovedScore
import com.example.sixtern.data.model.systemAttendanceScore
import com.example.sixtern.data.model.weightedTotal
import com.example.sixtern.data.model.dailyLogbookStatus
import com.example.sixtern.data.model.endTimeForToday
import com.example.sixtern.data.model.scheduleSummary
import com.example.sixtern.data.model.timeToMinutes
import com.example.sixtern.data.repository.AuthRepository
import com.example.sixtern.ui.logbook.LogbookFormActivity
import com.example.sixtern.ui.profile.MentorProfileViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanyScheduleTest {

    @Test
    fun scheduleSummary_collapsesContiguousDays() {
        val c = Company(
            workSchedule = mapOf(
                "Senin" to WorkDaySchedule("08:00", "17:00"),
                "Selasa" to WorkDaySchedule("08:00", "17:00"),
                "Rabu" to WorkDaySchedule("08:00", "17:00")
            )
        )
        assertEquals("Senin sampai Rabu \u2022 08:00 sampai 17:00", c.scheduleSummary())
    }

    @Test
    fun scheduleSummary_emptyFallsBackToLegacy() {
        val c = Company(
            workDays = listOf("Senin", "Selasa"),
            startTime = "09:00",
            endTime = "15:00"
        )
        assertTrue(c.scheduleSummary().contains("Senin, Selasa"))
        assertTrue(c.scheduleSummary().contains("09:00"))
    }

    @Test
    fun parseBenefits_readsLegacyString() {
        assertEquals(
            listOf("Uang saku", "Makan", "Transport", "Lain"),
            Company.parseBenefits("Uang saku, Makan;Transport\nLain")
        )
    }

    @Test
    fun normalizeTime_padsAndRejects() {
        assertEquals("08:05", MentorProfileViewModel.normalizeTime("8:5"))
        assertEquals("", MentorProfileViewModel.normalizeTime("25:00"))
        assertEquals("", MentorProfileViewModel.normalizeTime(""))
    }

    @Test
    fun isValidTime_checksRange() {
        assertTrue(MentorProfileViewModel.isValidTime("08:00"))
        assertFalse(MentorProfileViewModel.isValidTime("24:00"))
        assertFalse(MentorProfileViewModel.isValidTime("8 pagi"))
    }

    @Test
    fun fromCompany_mapsLegacyWorkDays() {
        val rows = MentorProfileViewModel.fromCompany(
            Company(workDays = listOf("Senin"), startTime = "08:00", endTime = "17:00")
        )
        assertEquals("08:00", rows.first { it.day == "Senin" }.start)
        assertTrue(rows.first { it.day == "Minggu" }.isOff)
    }

    @Test
    fun activeDays_prefersWorkDays() {
        val c = Company(workDays = listOf("Senin"))
        assertEquals(listOf("Senin"), c.activeDays())
    }

    @Test
    fun remainingSlots_subtractsTakenAndClampsAtZero() {
        val c = Company(internshipSlots = 5)
        assertEquals(3, AuthRepository.remainingSlots(c, 2))
        assertEquals(0, AuthRepository.remainingSlots(c, 9))
        assertEquals(5, AuthRepository.remainingSlots(c, 0))
    }

    @Test
    fun validateInternshipPeriod_acceptsValidRange() {
        assertNull(SixternUser.validateInternshipPeriod("2026-07-01", "2026-12-31"))
    }

    @Test
    fun validateInternshipPeriod_rejectsBlankAndInverted() {
        assertNotNull(SixternUser.validateInternshipPeriod("", "2026-12-31"))
        assertNotNull(SixternUser.validateInternshipPeriod("2026-07-01", ""))
        assertNotNull(SixternUser.validateInternshipPeriod("2026-12-31", "2026-07-01"))
        assertNotNull(SixternUser.validateInternshipPeriod("2026-07-01", "2026-07-01"))
        assertNotNull(SixternUser.validateInternshipPeriod("01-07-2026", "2026-12-31"))
    }

    @Test
    fun formatInternshipPeriod_formatsRange() {
        val formatted = SixternUser.formatInternshipPeriod("2026-07-01", "2026-12-31")
        assertTrue(formatted.contains("2026"))
        assertTrue(formatted.contains(" sampai "))
        assertEquals("-", SixternUser.formatInternshipPeriod("", "2026-12-31"))
    }

    @Test
    fun formatInternshipDate_formatsSingleOrDash() {
        val formatted = SixternUser.formatInternshipDate("2026-07-01")
        assertTrue(formatted.contains("2026"))
        assertEquals("-", SixternUser.formatInternshipDate(""))
    }

    @Test
    fun internshipProgress_countsElapsedTotalAndPercent() {
        val fmt = java.text.SimpleDateFormat(SixternUser.DATE_PATTERN, java.util.Locale.US)
        val mid = fmt.parse("2026-07-15")!!.time + 12 * 60 * 60 * 1000
        val (elapsed, total, percent) =
            SixternUser.internshipProgress("2026-07-01", "2026-07-31", mid)
        assertEquals(31, total)
        assertEquals(15, elapsed)
        assertEquals((15 * 100) / 31, percent)
    }

    @Test
    fun internshipProgress_clampsBeforeAndAfter() {
        val fmt = java.text.SimpleDateFormat(SixternUser.DATE_PATTERN, java.util.Locale.US)
        val before = fmt.parse("2026-06-01")!!.time
        val after = fmt.parse("2026-08-01")!!.time + 12 * 60 * 60 * 1000
        val (e1, t1, p1) = SixternUser.internshipProgress("2026-07-01", "2026-07-31", before)
        assertEquals(31, t1)
        assertEquals(0, e1)
        assertEquals(0, p1)
        val (e2, t2, p2) = SixternUser.internshipProgress("2026-07-01", "2026-07-31", after)
        assertEquals(31, t2)
        assertEquals(31, e2)
        assertEquals(100, p2)
        // Invalid / kosong -> nol semua.
        assertEquals(Triple(0, 0, 0), SixternUser.internshipProgress("", "2026-07-31", before))
    }

    @Test
    fun timeToMinutes_parsesValidAndRejectsInvalid() {
        assertEquals(1020, timeToMinutes("17:00"))
        assertEquals(485, timeToMinutes("08:05"))
        assertEquals(null, timeToMinutes(""))
        assertEquals(null, timeToMinutes("24:00"))
        assertEquals(null, timeToMinutes("8 pagi"))
    }

    @Test
    fun dailyLogbookStatus_doneOpenMissed() {
        assertEquals(
            DailyLogbookStatus.DONE,
            dailyLogbookStatus(hasLogbookToday = true, endTimeToday = "17:00", nowMinutes = 1200)
        )
        assertEquals(
            DailyLogbookStatus.OPEN,
            dailyLogbookStatus(hasLogbookToday = false, endTimeToday = "17:00", nowMinutes = 1019)
        )
        assertEquals(
            DailyLogbookStatus.MISSED,
            dailyLogbookStatus(hasLogbookToday = false, endTimeToday = "17:00", nowMinutes = 1021)
        )
        // Jam batas tidak valid -> anggap masih terbuka.
        assertEquals(
            DailyLogbookStatus.OPEN,
            dailyLogbookStatus(hasLogbookToday = false, endTimeToday = "", nowMinutes = 1400)
        )
    }

    @Test
    fun endTimeForToday_fallsBackToLegacy() {
        val c = Company(endTime = "16:30")
        val today = com.example.sixtern.data.model.todayDayName()
        val scheduled = c.copy(
            workSchedule = mapOf(today to WorkDaySchedule("08:00", "15:45"))
        )
        assertEquals("15:45", scheduled.endTimeForToday())
        assertEquals("16:30", c.endTimeForToday())
    }

    @Test
    fun attendancePercentage_countsPresentOverElapsed() {
        assertEquals(50, attendancePercentage(presentDays = 5, elapsedDays = 10))
        assertEquals(100, attendancePercentage(presentDays = 10, elapsedDays = 10))
        // Kelebihan hari tetap dijepit 100; belum berjalan / belum hadir -> 0.
        assertEquals(100, attendancePercentage(presentDays = 12, elapsedDays = 10))
        assertEquals(0, attendancePercentage(presentDays = 0, elapsedDays = 10))
        assertEquals(0, attendancePercentage(presentDays = 5, elapsedDays = 0))
    }

    @Test
    fun countWorkdays_skipsWeekendsForMonFriCompany() {
        val monFri = listOf("Senin", "Selasa", "Rabu", "Kamis", "Jumat")
        val fmt = java.text.SimpleDateFormat(SixternUser.DATE_PATTERN, java.util.Locale.US)
        // Minggu pertama Juli 2026: 1=Senin … 5=Jumat, 6-7=Sabtu/Minggu.
        val fridayNoon = fmt.parse("2026-07-03")!!.time + 12 * 60 * 60 * 1000
        // Total 7 hari kalender -> hanya 5 hari kerja; berjalan s/d Jumat = 3.
        val (elapsed, total) =
            countWorkdays("2026-07-01", "2026-07-07", monFri, fridayNoon)
        assertEquals(5, total)
        assertEquals(3, elapsed)
        // Setelah periode selesai: elapsed menyusul total (5, bukan 7).
        val after = fmt.parse("2026-07-08")!!.time + 12 * 60 * 60 * 1000
        val (e2, t2) = countWorkdays("2026-07-01", "2026-07-07", monFri, after)
        assertEquals(5, t2)
        assertEquals(5, e2)
        // Sebelum mulai: belum ada hari berjalan, tapi total 5 hari kerja.
        val before = fmt.parse("2026-06-01")!!.time
        assertEquals(0 to 5, countWorkdays("2026-07-01", "2026-07-07", monFri, before))
        assertEquals(0 to 0, countWorkdays("", "2026-07-07", monFri, fridayNoon))
        assertEquals(0 to 0, countWorkdays("2026-07-01", "2026-07-07", emptyList(), fridayNoon))
    }

    @Test
    fun evaluationHelpers_weightGradePredicate() {
        // 50% mentor + 30% prodi (Tafsir 1) + 20% presensi sistem.
        assertEquals(94.45, weightedTotal(94.5, 92.0, 98.0), 0.001)
        assertEquals("A", gradeOf(94.45))
        assertEquals("A+", gradeOf(98.0))
        assertEquals("Sangat Memuaskan", predicateOf(94.45))
        assertEquals("Memuaskan", predicateOf(82.0))
    }

    @Test
    fun prodiApprovedScore_gatedByFinalized() {
        // Tafsir 1: komponen prodi = nilai mentor bila finalized, 0 bila belum.
        val finalized = Evaluation(
            studentId = "s1", mentorScore = 85.0,
            status = Evaluation.STATUS_FINALIZED
        )
        val submitted = Evaluation(
            studentId = "s1", mentorScore = 85.0,
            status = Evaluation.STATUS_SUBMITTED
        )
        val draft = Evaluation(studentId = "s1", mentorScore = 85.0)
        assertEquals(85.0, prodiApprovedScore(finalized), 0.0)
        assertEquals(0.0, prodiApprovedScore(submitted), 0.0)
        assertEquals(0.0, prodiApprovedScore(draft), 0.0)
        assertEquals(0.0, prodiApprovedScore(null), 0.0)
    }

    @Test
    fun systemAttendanceScore_averagesValidAndLogbook() {
        // (80% valid + 50% logbook) / 2 = 65.
        assertEquals(65.0, systemAttendanceScore(80, 5, 10), 0.001)
        assertEquals(0.0, systemAttendanceScore(0, 0, 0), 0.0)
        assertEquals(50.0, systemAttendanceScore(100, 0, 10), 0.001)
        assertEquals(100.0, systemAttendanceScore(100, 10, 10), 0.001)
        // Clamp aman: logbook berlebih tidak melebihi 100.
        assertEquals(90.0, systemAttendanceScore(80, 20, 10), 0.001)
    }

    @Test
    fun weightedTotal_tafsir1_unapprovedLoses30Percent() {
        // Mentor 80 + belum finalized (prodi 0) + sistem 60:
        // 80*0.5 + 0*0.3 + 60*0.2 = 52.
        assertEquals(52.0, weightedTotal(80.0, 0.0, 60.0), 0.001)
        // Setelah finalized: 80*0.5 + 80*0.3 + 60*0.2 = 76.
        assertEquals(76.0, weightedTotal(80.0, 80.0, 60.0), 0.001)
    }

    @Test
    fun logbookHtml_detectsTaggedText() {
        // Teks ber-tag dari toolbar -> disimpan apa adanya (tanpa framework).
        assertTrue(LogbookFormActivity.containsHtmlTag("Kerja <b>bagus</b> hari ini"))
        assertTrue(LogbookFormActivity.containsHtmlTag("<ul><li>satu</li></ul>"))
        assertFalse(LogbookFormActivity.containsHtmlTag("Hari ini magang biasa"))
        assertFalse(LogbookFormActivity.containsHtmlTag(""))
    }

    @Test
    fun mentorGradeOf_mapsScoreToABCD() {
        // Batas form penilaian mentor: A >= 85, B >= 70, C >= 55, D sisanya.
        assertEquals("A", mentorGradeOf(100.0))
        assertEquals("A", mentorGradeOf(85.0))
        assertEquals("B", mentorGradeOf(84.9))
        assertEquals("B", mentorGradeOf(70.0))
        assertEquals("C", mentorGradeOf(69.9))
        assertEquals("C", mentorGradeOf(55.0))
        assertEquals("D", mentorGradeOf(54.9))
        assertEquals("D", mentorGradeOf(0.0))
    }

    @Test
    fun competencyPercentOrNull_clampsAndRejects() {
        assertEquals(85, competencyPercentOrNull("85"))
        assertEquals(100, competencyPercentOrNull("150"))
        assertEquals(0, competencyPercentOrNull("-5"))
        // Kosong / tidak valid -> null agar form tampilkan 0 & pesan grade.
        assertNull(competencyPercentOrNull(""))
        assertNull(competencyPercentOrNull("bagus"))
    }
}
