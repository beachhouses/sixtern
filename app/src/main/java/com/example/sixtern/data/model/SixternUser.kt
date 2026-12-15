package com.example.sixtern.data.model

data class SixternUser(
    val uid: String = "",
    val role: String = ROLE_MAHASISWA,
    val name: String = "",
    val email: String = "",
    val nim: String? = null,
    val major: String = DEFAULT_MAJOR,
    val university: String = DEFAULT_UNIVERSITY,
    val photoUrl: String? = null,
    val companyId: String? = null,
    // Profil tambahan mahasiswa
    val bio: String = "",
    val age: String = "",
    val phone: String = "",
    val skills: List<String> = emptyList(),
    val portfolioUrl: String = "",
    /** Link LinkedIn mahasiswa (opsional), terpisah dari portfolio & CV. */
    val linkedinUrl: String = "",
    val cvUrl: String = "",
    // Status pengajuan magang
    val internshipStatus: String = STATUS_PENDING,
    val rejectionReason: String = "",
    /** Waktu (epoch millis) status pengajuan terakhir berubah — untuk badge "belum dilihat". */
    val statusUpdatedAt: Long = 0,
    // Periode magang yang diajukan mahasiswa (+ surat permohonan wajib).
    /** Tanggal mulai magang, format yyyy-MM-dd (mis. "2026-07-01"). */
    val internshipStartDate: String = "",
    /** Tanggal selesai magang, format yyyy-MM-dd (mis. "2026-12-31"). */
    val internshipEndDate: String = "",
    /**
     * Surat permohonan magang (PDF, data URI Base64) — wajib saat mengajukan.
     * Pola sama seperti logo perusahaan: disimpan ringan agar tanpa Storage
     * berbayar (maks ~1.5MB file asli).
     */
    val applicationLetterUrl: String = "",
    /**
     * Status verifikasi akun oleh prodi. Default "verified" agar akun lama
     * (tanpa field ini di Firestore) tetap bisa masuk. Pendaftaran baru
     * selalu dimulai dari "pending" sampai disetujui prodi.
     */
    val accountStatus: String = ACCOUNT_VERIFIED
) {
    /**
     * True bila akun belum boleh memakai fitur penuh karena belum disetujui
     * prodi: menunggu verifikasi (pending) ATAU ditolak prodi. Keduanya hanya
     * boleh membuka Beranda (kartu status akun) dan tab Profil/edit profil.
     */
    val hasLimitedAccess: Boolean
        get() = accountStatus == ACCOUNT_PENDING || accountStatus == ACCOUNT_REJECTED

    companion object {
        const val ROLE_MAHASISWA = "mahasiswa"
        const val ROLE_MENTOR = "mentor"
        const val ROLE_PRODI = "prodi"
        const val COLLECTION = "users"

        /** Panjang NIM yang valid: tepat 9 digit angka. */
        const val NIM_LENGTH = 9

        /**
         * True bila NIM tepat [NIM_LENGTH] digit angka (spasi di tepi diabaikan).
         * Dipakai form registrasi mahasiswa (input dibatasi `maxLength=9` dan
         * `digits=0123456789`) agar NIM tidak bisa berisi huruf/simbol.
         */
        fun isValidNim(nim: String?): Boolean {
            val clean = nim?.trim().orEmpty()
            return clean.length == NIM_LENGTH && clean.all { it in '0'..'9' }
        }

        /** Panjang minimal nama lengkap saat mendaftar (mahasiswa & mentor). */
        const val MIN_NAME_LENGTH = 5

        /** Panjang minimal kata sandi saat mendaftar (mahasiswa & mentor). */
        const val MIN_PASSWORD_LENGTH = 6

        /** Pola email standar: nama@domain.tld (tanpa spasi, TLD minimal 2 huruf). */
        private val EMAIL_PATTERN =
            Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

        /** True bila [email] berformat email yang wajar (spasi di tepi diabaikan). */
        fun isValidEmail(email: String?): Boolean =
            EMAIL_PATTERN.matches(email?.trim().orEmpty())

        /**
         * Pesan kesalahan nama lengkap, null bila valid.
         * Aturan sama untuk daftar mahasiswa dan daftar mentor: minimal
         * [MIN_NAME_LENGTH] karakter setelah spasi tepi dibuang.
         */
        fun nameError(name: String?): String? {
            val clean = name?.trim().orEmpty()
            return when {
                clean.isEmpty() -> "Nama lengkap wajib diisi"
                clean.length < MIN_NAME_LENGTH ->
                    "Nama lengkap minimal $MIN_NAME_LENGTH karakter"
                else -> null
            }
        }

        /** Pesan kesalahan email (kosong / format salah), null bila valid. */
        fun emailError(email: String?): String? {
            val clean = email?.trim().orEmpty()
            return when {
                clean.isEmpty() -> "Email wajib diisi"
                !isValidEmail(clean) -> "Format email tidak valid (contoh: nama@email.com)"
                else -> null
            }
        }

        /** Pesan kesalahan kata sandi, null bila valid (minimal 6 karakter). */
        fun passwordError(password: String?): String? = when {
            password.isNullOrEmpty() -> "Kata sandi wajib diisi"
            password.length < MIN_PASSWORD_LENGTH ->
                "Kata sandi minimal $MIN_PASSWORD_LENGTH karakter"
            else -> null
        }

        /** Identitas kampus tetap (TI USU) — dipakai sebagai fallback tampilan. */
        const val DEFAULT_UNIVERSITY = "Universitas Sumatera Utara"
        const val DEFAULT_MAJOR = "Teknologi Informasi"

        const val STATUS_PENDING = "pending"
        const val STATUS_ACCEPTED = "accepted"
        const val STATUS_REJECTED = "rejected"

        /** Format tanggal periode magang: yyyy-MM-dd (mis. "2026-07-01"). */
        const val DATE_PATTERN = "yyyy-MM-dd"

        /** Batas ukuran surat permohonan (file asli): 1.5MB agar hemat Firestore. */
        const val MAX_LETTER_BYTES = 1_500_000

        /**
         * Validasi periode magang: kedua tanggal wajib ada, format yyyy-MM-dd,
         * tanggal mulai harus sebelum tanggal selesai.
         * @return null bila valid, pesan error (Indonesia) bila tidak.
         */
        fun validateInternshipPeriod(start: String, end: String): String? {
            if (start.isBlank() || end.isBlank()) return "Tanggal masuk dan tanggal selesai magang wajib diisi"
            val fmt = java.text.SimpleDateFormat(DATE_PATTERN, java.util.Locale.US).apply {
                isLenient = false
            }
            val startDate = try { fmt.parse(start) } catch (e: Exception) { null }
            val endDate = try { fmt.parse(end) } catch (e: Exception) { null }
            if (startDate == null || endDate == null) return "Format tanggal magang tidak valid"
            if (!startDate.before(endDate)) return "Tanggal masuk magang harus sebelum tanggal selesai"
            return null
        }

        /**
         * Format tampilan periode magang: "01 Jul 2026 sampai 31 Des 2026".
         * Salah satu kosong -> "-".
         */
        fun formatInternshipPeriod(start: String, end: String): String {
            if (start.isBlank() || end.isBlank()) return "-"
            return try {
                val parser = java.text.SimpleDateFormat(DATE_PATTERN, java.util.Locale.US)
                val display = java.text.SimpleDateFormat("dd MMM yyyy", java.util.Locale("id"))
                val s = parser.parse(start) ?: return "$start sampai $end"
                val e = parser.parse(end) ?: return "$start sampai $end"
                display.format(s) + " sampai " + display.format(e)
            } catch (e: Exception) {
                "$start sampai $end"
            }
        }

        /**
         * Format satu tanggal "yyyy-MM-dd" -> "01 Jul 2026".
         * Kosong / tidak valid -> "-".
         */
        fun formatInternshipDate(iso: String): String {
            if (iso.isBlank()) return "-"
            return try {
                val parser = java.text.SimpleDateFormat(DATE_PATTERN, java.util.Locale.US)
                val display = java.text.SimpleDateFormat("dd MMM yyyy", java.util.Locale("id"))
                val date = parser.parse(iso) ?: return iso
                display.format(date)
            } catch (e: Exception) {
                iso
            }
        }

        /**
         * Progres magang dari periode [startIso] - [endIso] terhadap [todayMillis].
         * @return Triple(hariBerjalan, totalHari, persen 0-100).
         * - Tanggal kosong/tidak valid -> Triple(0, 0, 0).
         * - Hari berjalan dihitung inklusif mulai tanggal masuk, dibatasi 0..total.
         */
        fun internshipProgress(
            startIso: String,
            endIso: String,
            todayMillis: Long = System.currentTimeMillis()
        ): Triple<Int, Int, Int> {
            return try {
                if (startIso.isBlank() || endIso.isBlank()) return Triple(0, 0, 0)
                val parser = java.text.SimpleDateFormat(DATE_PATTERN, java.util.Locale.US).apply {
                    isLenient = false
                }
                val start = parser.parse(startIso)?.time ?: return Triple(0, 0, 0)
                val end = parser.parse(endIso)?.time ?: return Triple(0, 0, 0)
                if (end < start) return Triple(0, 0, 0)
                val dayMs = 24L * 60 * 60 * 1000
                // Samakan ke tengah malam agar perbandingan hari stabil.
                fun midnight(millis: Long): Long {
                    val cal = java.util.Calendar.getInstance().apply { timeInMillis = millis }
                    cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
                    cal.set(java.util.Calendar.MINUTE, 0)
                    cal.set(java.util.Calendar.SECOND, 0)
                    cal.set(java.util.Calendar.MILLISECOND, 0)
                    return cal.timeInMillis
                }
                val total = ((midnight(end) - midnight(start)) / dayMs).toInt() + 1
                if (total <= 0) return Triple(0, 0, 0)
                val elapsed = (((midnight(todayMillis) - midnight(start)) / dayMs).toInt() + 1)
                    .coerceIn(0, total)
                val percent = ((elapsed * 100) / total).coerceIn(0, 100)
                Triple(elapsed, total, percent)
            } catch (e: Exception) {
                Triple(0, 0, 0)
            }
        }

        /**
         * True bila mahasiswa masih punya pengajuan AKTIF (pending / diterima)
         * di perusahaan LAIN, sehingga belum bisa mengajukan ke [targetCompanyId].
         *
         * Pengajuan yang sudah DITOLAK mentor tidak lagi menghalangi: mahasiswa
         * bebas mengajukan ke perusahaan mana pun (perbaikan 13 Des 2026:
         * dulu companyId yang tertinggal setelah penolakan membuat tombol
         * ajukan di semua perusahaan lain ikut terkunci).
         */
        fun blocksOtherApplication(
            appliedCompanyId: String?,
            appliedStatus: String,
            targetCompanyId: String
        ): Boolean {
            val applied = appliedCompanyId?.trim().orEmpty()
            if (applied.isEmpty() || applied == targetCompanyId) return false
            return appliedStatus == STATUS_PENDING || appliedStatus == STATUS_ACCEPTED
        }

        const val ACCOUNT_PENDING = "pending"
        const val ACCOUNT_VERIFIED = "verified"
        const val ACCOUNT_REJECTED = "rejected"

        /**
         * Aturan gerbang login berdasarkan status verifikasi prodi:
         * - pending: mahasiswa & mentor tetap boleh masuk (mode terbatas),
         *   akun prodi ditolak karena prodi tidak butuh verifikasi.
         * - rejected: mahasiswa tetap boleh masuk untuk memperbarui profil
         *   (mode terbatas), mentor yang ditolak belum boleh masuk.
         * - verified / nilai lain (akun lama tanpa field) -> boleh masuk.
         */
        fun allowsSignIn(role: String, accountStatus: String): Boolean = when (accountStatus) {
            ACCOUNT_PENDING -> role != ROLE_PRODI
            ACCOUNT_REJECTED -> role == ROLE_MAHASISWA
            else -> true
        }
    }
}
