package com.example.sixtern.data.repository

import com.example.sixtern.data.model.CampusInfo
import com.example.sixtern.data.model.Company
import com.example.sixtern.data.model.DAY_ORDER
import com.example.sixtern.data.model.PasswordReset
import com.example.sixtern.data.model.SixternUser
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class AuthRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    suspend fun signIn(email: String, password: String): SixternUser {
        val result = auth.signInWithEmailAndPassword(email, password).await()
        val uid = result.user?.uid ?: throw IllegalStateException("UID kosong setelah login")
        val user = getUser(uid) ?: throw IllegalStateException("Profil pengguna tidak ditemukan")
        // Akun baru menunggu persetujuan prodi sebelum fitur penuh terbuka.
        // Mahasiswa & mentor yang masih pending TETAP boleh masuk: aplikasi
        // mengarahkan mereka ke mode terbatas (mahasiswa: hanya melengkapi
        // profil; mentor: kartu menunggu verifikasi) sampai prodi menyetujui.
        // Mahasiswa yang DITOLAK prodi juga tetap boleh masuk dengan mode
        // terbatas yang sama agar profilnya masih bisa diperbarui.
        if (!SixternUser.allowsSignIn(user.role, user.accountStatus)) {
            throw IllegalStateException(
                if (user.accountStatus == SixternUser.ACCOUNT_REJECTED) {
                    "ACCOUNT_REJECTED"
                } else {
                    "ACCOUNT_PENDING"
                }
            )
        }
        return user
    }

    suspend fun signUpStudent(
        email: String,
        password: String,
        name: String,
        nim: String,
        companyId: String
    ): SixternUser {
        val result = auth.createUserWithEmailAndPassword(email, password).await()
        val uid = result.user?.uid ?: throw IllegalStateException("UID kosong setelah daftar")
        val user = SixternUser(
            uid = uid,
            role = SixternUser.ROLE_MAHASISWA,
            name = name,
            email = email,
            nim = nim,
            companyId = companyId.ifBlank { null },
            // Pendaftar baru selalu pending: bisa login tetapi mode terbatas
            // (hanya melengkapi profil) sampai prodi menyetujui.
            accountStatus = SixternUser.ACCOUNT_PENDING
        )
        saveUser(user)
        return user
    }

    suspend fun signUpMentorBasic(
        email: String,
        password: String,
        name: String
    ): SixternUser {
        val result = auth.createUserWithEmailAndPassword(email, password).await()
        val uid = result.user?.uid ?: throw IllegalStateException("UID kosong setelah daftar")
        val user = SixternUser(
            uid = uid,
            role = SixternUser.ROLE_MENTOR,
            name = name,
            email = email,
            // Pendaftar baru selalu pending: tetap bisa login dalam mode
            // terbatas (Beranda, Notifikasi, Akun) sampai prodi menyetujui.
            accountStatus = SixternUser.ACCOUNT_PENDING
        )
        saveUser(user)
        return user
    }

    suspend fun signUpMentor(
        email: String,
        password: String,
        name: String,
        company: Company
    ): Pair<SixternUser, Company> {
        val result = auth.createUserWithEmailAndPassword(email, password).await()
        val uid = result.user?.uid ?: throw IllegalStateException("UID kosong setelah daftar")
        val user = SixternUser(
            uid = uid,
            role = SixternUser.ROLE_MENTOR,
            name = name,
            email = email,
            accountStatus = SixternUser.ACCOUNT_VERIFIED
        )
        saveUser(user)
        val companyRef = firestore.collection(Company.COLLECTION).document()
        val savedCompany = company.copy(id = companyRef.id, mentorId = uid)
        companyRef.set(savedCompany).await()
        return user to savedCompany
    }

    suspend fun getCompanyByMentor(mentorId: String): Company? {
        val snapshot = firestore.collection(Company.COLLECTION)
            .whereEqualTo("mentorId", mentorId)
            .limit(1)
            .get()
            .await()
        return snapshot.documents.firstOrNull()?.let { normalizeCompany(it.id, it.data) }
    }

    suspend fun saveCompany(company: Company): Company {
        val ref = if (company.id.isBlank()) {
            firestore.collection(Company.COLLECTION).document()
        } else {
            firestore.collection(Company.COLLECTION).document(company.id)
        }
        val saved = company.copy(id = ref.id)
        // Tulis sebagai Map agar field benefits/workSchedule fleksibel
        // (list vs string lama) dan tidak butuh custom serializer.
        val payload = hashMapOf(
            "id" to saved.id,
            "mentorId" to saved.mentorId,
            "name" to saved.name,
            "description" to saved.description,
            "bannerUrl" to saved.bannerUrl,
            "logoUrl" to saved.logoUrl,
            "internshipSlots" to saved.internshipSlots,
            "benefits" to saved.benefits,
            "workDays" to saved.workDays,
            "startTime" to saved.startTime,
            "endTime" to saved.endTime,
            "workSchedule" to saved.workSchedule.mapValues { (_, v) ->
                mapOf("start" to v.start, "end" to v.end)
            },
            "location" to saved.location,
            "radiusMeters" to saved.radiusMeters,
            // Perusahaan baru belum terverifikasi; yang lama mempertahankan statusnya.
            "verified" to if (company.id.isBlank()) false else saved.verified,
            // Kerja sama baru selalu aktif; menyimpan ulang mempertahankan nilai lama
            // agar perusahaan yang sudah dihentikan prodi tidak muncul lagi.
            "partnershipActive" to saved.partnershipActive
        )
        ref.set(payload).await()
        return saved
    }

    suspend fun getUser(uid: String): SixternUser? {
        val snapshot = firestore.collection(SixternUser.COLLECTION).document(uid).get().await()
        return snapshot.toObject(SixternUser::class.java)
    }

    suspend fun saveUser(user: SixternUser) {
        // Tulis sebagai Map eksplisit agar field accountStatus selalu tersimpan
        // ke Firestore — tidak bergantung pada default value serializer Kotlin.
        val payload = hashMapOf(
            "uid" to user.uid,
            "role" to user.role,
            "name" to user.name,
            "email" to user.email,
            "nim" to (user.nim ?: ""),
            "major" to user.major,
            "university" to user.university,
            "photoUrl" to (user.photoUrl ?: ""),
            "companyId" to (user.companyId ?: ""),
            "bio" to user.bio,
            "age" to user.age,
            "phone" to user.phone,
            "skills" to user.skills,
            "portfolioUrl" to user.portfolioUrl,
            "linkedinUrl" to user.linkedinUrl,
            "cvUrl" to user.cvUrl,
            "internshipStatus" to user.internshipStatus,
            "rejectionReason" to user.rejectionReason,
            "statusUpdatedAt" to user.statusUpdatedAt,
            // Periode magang + surat permohonan (wajib diisi saat mengajukan).
            "internshipStartDate" to user.internshipStartDate,
            "internshipEndDate" to user.internshipEndDate,
            "applicationLetterUrl" to user.applicationLetterUrl,
            "accountStatus" to user.accountStatus
        )
        firestore.collection(SixternUser.COLLECTION).document(user.uid).set(payload).await()
    }

    /**
     * Daftar mahasiswa pengaju: users ber-role mahasiswa yang companyId-nya
     * menunjuk ke perusahaan ini. Dipakai kartu notifikasi + daftar di
     * beranda mentor. Urut abjad nama agar stabil.
     */
    suspend fun getStudentsByCompany(companyId: String): List<SixternUser> {
        if (companyId.isBlank()) return emptyList()
        val snapshot = firestore.collection(SixternUser.COLLECTION)
            .whereEqualTo("companyId", companyId)
            .get()
            .await()
        return snapshot.documents.mapNotNull { doc ->
            try {
                doc.toObject(SixternUser::class.java)
            } catch (e: Exception) {
                null
            }
        }.filter { it.role == SixternUser.ROLE_MAHASISWA }
            .sortedBy { it.name.lowercase() }
    }

    /**
     * Versi realtime dari getStudentsByCompany.
     * Firestore addSnapshotListener push update setiap ada perubahan dokumen
     * di koleksi users yang companyId-nya cocok — tanpa perlu polling.
     */
    /** Update field profil tambahan mahasiswa (bio, age, phone, skills, portfolio, linkedin, cv). */
    suspend fun updateStudentProfile(
        uid: String,
        bio: String,
        age: String,
        phone: String,
        skills: List<String>,
        portfolioUrl: String,
        linkedinUrl: String = "",
        cvUrl: String = ""
    ) {
        firestore.collection(SixternUser.COLLECTION).document(uid).update(
            mapOf(
                "bio" to bio,
                "age" to age,
                "phone" to phone,
                "skills" to skills,
                "portfolioUrl" to portfolioUrl,
                "linkedinUrl" to linkedinUrl,
                "cvUrl" to cvUrl
            )
        ).await()
    }

    /** Observe dokumen user (mahasiswa) secara realtime — untuk notifikasi status pengajuan. */
    fun observeUserByUid(uid: String): Flow<SixternUser?> = callbackFlow {
        if (uid.isBlank()) {
            trySend(null)
            close()
            return@callbackFlow
        }
        val registration = firestore.collection(SixternUser.COLLECTION).document(uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null || !snapshot.exists()) {
                    trySend(null)
                    return@addSnapshotListener
                }
                val user = try { snapshot.toObject(SixternUser::class.java) } catch (e: Exception) { null }
                trySend(user)
            }
        awaitClose { registration.remove() }
    }

    /** Update status pengajuan magang mahasiswa (accepted/rejected) + alasan tolak. */
    suspend fun updateInternshipStatus(uid: String, status: String, reason: String) {
        firestore.collection(SixternUser.COLLECTION).document(uid).update(
            mapOf(
                "internshipStatus" to status,
                "rejectionReason" to reason,
                "statusUpdatedAt" to System.currentTimeMillis()
            )
        ).await()
    }

    /**
     * Batalkan / reset status pengajuan: companyId & periode + surat dihapus,
     * status direset pending agar mahasiswa bebas mengajukan ke tempat lain.
     */
    suspend fun removeStudentFromCompany(uid: String) {
        firestore.collection(SixternUser.COLLECTION).document(uid).update(
            mapOf(
                "companyId" to FieldValue.delete(),
                "internshipStatus" to SixternUser.STATUS_PENDING,
                "rejectionReason" to "",
                "internshipStartDate" to "",
                "internshipEndDate" to "",
                "applicationLetterUrl" to "",
                "statusUpdatedAt" to System.currentTimeMillis()
            )
        ).await()
    }

    fun observeStudentsByCompany(companyId: String): Flow<List<SixternUser>> = callbackFlow {
        if (companyId.isBlank()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val registration = firestore.collection(SixternUser.COLLECTION)
            .whereEqualTo("companyId", companyId)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val list = snapshot.documents.mapNotNull { doc ->
                    try { doc.toObject(SixternUser::class.java) } catch (e: Exception) { null }
                }.filter { it.role == SixternUser.ROLE_MAHASISWA }
                    .sortedBy { it.name.lowercase() }
                trySend(list)
            }
        awaitClose { registration.remove() }
    }

    /**
     * Daftar semua perusahaan.
     *
     * Catatan (13 Des 2026): filter `verifiedOnly` DIHAPUS. Beranda mahasiswa
     * kini menampilkan SEMUA perusahaan yang kerja samanya masih aktif
     * (`partnershipActive`), termasuk yang belum diverifikasi prodi. Yang
     * belum terverifikasi tetap tampil dengan penanda dan belum bisa diajukan.
     * Perusahaan yang kerja samanya dihentikan prodi tetap dikembalikan di
     * sini agar layar prodi bisa menampilkannya lagi untuk diaktifkan ulang.
     */
    suspend fun getCompanies(forceServer: Boolean = false): List<Company> {
        val query = firestore.collection(Company.COLLECTION)
        val snapshot = if (forceServer) {
            // Muat Ulang di beranda: paksa baca dari server agar dokumen
            // perusahaan yang baru disimpan mentor langsung terlihat.
            // Tanpa ini Firestore bisa menyajikan cache lokal yang basi.
            query.get(com.google.firebase.firestore.Source.SERVER).await()
        } else {
            query.get().await()
        }
        return snapshot.documents.mapNotNull { normalizeCompany(it.id, it.data) }
    }

    /**
     * Jumlah mahasiswa yang companyId-nya menunjuk ke tiap id perusahaan.
     * Dipakai kartu & detail untuk menghitung "Sisa X dari Y slot".
     */
    suspend fun countStudentsByCompany(companyIds: List<String>): Map<String, Int> {
        if (companyIds.isEmpty()) return emptyMap()
        val snapshot = firestore.collection(SixternUser.COLLECTION)
            .whereIn("companyId", companyIds.take(10))
            .get()
            .await()
        val counts = mutableMapOf<String, Int>()
        for (doc in snapshot.documents) {
            val cid = (doc.getString("companyId")).orEmpty()
            if (cid.isNotBlank()) counts[cid] = (counts[cid] ?: 0) + 1
        }
        return counts
    }

    // ===================== Fungsi untuk role Prodi =====================

    /** Daftar user per role, realtime (mahasiswa / mentor / prodi). */
    fun observeUsersByRole(role: String): Flow<List<SixternUser>> = callbackFlow {
        if (role.isBlank()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val registration = firestore.collection(SixternUser.COLLECTION)
            .whereEqualTo("role", role)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val list = snapshot.documents.mapNotNull { doc ->
                    try { doc.toObject(SixternUser::class.java) } catch (e: Exception) { null }
                }.sortedBy { it.name.lowercase() }
                trySend(list)
            }
        awaitClose { registration.remove() }
    }

    /** Setujui / tolak pendaftaran akun (mahasiswa & mentor) oleh prodi. */
    suspend fun updateAccountStatus(uid: String, status: String) {
        firestore.collection(SixternUser.COLLECTION).document(uid)
            .update(mapOf("accountStatus" to status)).await()
    }

    /** Daftar semua perusahaan, realtime — untuk verifikasi & statistik prodi. */
    fun observeCompaniesRealtime(): Flow<List<Company>> = callbackFlow {
        val registration = firestore.collection(Company.COLLECTION)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val list = snapshot.documents.mapNotNull { normalizeCompany(it.id, it.data) }
                    .sortedBy { it.name.lowercase() }
                trySend(list)
            }
        awaitClose { registration.remove() }
    }

    /**
     * Verifikasi / batalkan verifikasi perusahaan oleh prodi.
     * Saat diverifikasi, kerja sama ikut diaktifkan kembali agar perusahaan
     * yang pernah dihentikan tidak tertahan tersembunyi (verifikasi = siap
     * tampil di beranda mahasiswa). Pembatalan verifikasi tidak mengubah
     * status kerja sama.
     */
    suspend fun updateCompanyVerified(companyId: String, verified: Boolean) {
        val payload = mutableMapOf<String, Any>("verified" to verified)
        if (verified) payload["partnershipActive"] = true
        firestore.collection(Company.COLLECTION).document(companyId)
            .update(payload).await()
    }

    /**
     * Hentikan / aktifkan kembali kerja sama prodi dengan perusahaan.
     * Saat dihentikan, perusahaan tidak tampil di beranda mahasiswa dan
     * pengajuan baru ditutup; data peserta yang sudah berjalan tidak diubah.
     *
     * Pengajuan yang belum diterima ikut dilepas (companyId & periode dihapus,
     * status kembali pending) agar mahasiswa tidak terkunci di perusahaan yang
     * sudah tidak tampil di beranda. Peserta yang sudah `accepted` dibiarkan
     * agar magangnya tetap berjalan.
     */
    suspend fun updateCompanyPartnership(companyId: String, active: Boolean) {
        firestore.collection(Company.COLLECTION).document(companyId)
            .update(mapOf("partnershipActive" to active)).await()
        if (active) return
        try {
            val applicants = getStudentsByCompany(companyId)
            applicants
                .filter { it.internshipStatus != SixternUser.STATUS_ACCEPTED }
                .forEach { removeStudentFromCompany(it.uid) }
        } catch (e: Exception) {
            // Gagal melepas pengaju tidak boleh menggagalkan penghentian kerja sama.
        }
    }

    /** Identitas kampus (nama, prodi, logo) — dokumen tunggal campus/info. */
    suspend fun getCampusInfo(): CampusInfo? {
        val doc = firestore.collection(CampusInfo.COLLECTION)
            .document(CampusInfo.DOC_ID).get().await()
        return if (doc.exists()) doc.toObject(CampusInfo::class.java) else null
    }

    suspend fun saveCampusInfo(info: CampusInfo) {
        firestore.collection(CampusInfo.COLLECTION)
            .document(CampusInfo.DOC_ID).set(info).await()
    }

    companion object {
        /** Sisa slot = kuota - pendaftar; minimal 0 agar tak negatif. */
        fun remainingSlots(company: Company, taken: Int): Int =
            (company.internshipSlots - taken).coerceAtLeast(0)
    }

    /** Normalisasi dokumen companies agar format lama & baru sama-sama terbaca. */
    private fun normalizeCompany(id: String, data: Map<String, Any?>?): Company? {
        if (data == null) return null
        @Suppress("UNCHECKED_CAST")
        fun str(key: String): String = (data[key] as? String).orEmpty()
        @Suppress("UNCHECKED_CAST")
        fun strList(key: String): List<String> =
            (data[key] as? List<*>)?.filterIsInstance<String>() ?: emptyList()
        fun num(key: String, fallback: Number): Number = (data[key] as? Number) ?: fallback
        val workSchedule = Company.parseSchedule(data["workSchedule"])
        val workDays = strList("workDays").ifEmpty {
            DAY_ORDER.filter { workSchedule[it]?.isActive == true }
        }
        val firstActive = DAY_ORDER.firstOrNull { workSchedule[it]?.isActive == true }
        return Company(
            // Selalu pakai document id: field "id" lama bisa saja tidak sinkron
            // (mis. dokumen digandakan manual). Verifikasi prodi menulis ke
            // companies/{document id}, jadi id inilah yang harus dipakai.
            id = id,
            mentorId = str("mentorId"),
            name = str("name"),
            description = str("description"),
            bannerUrl = str("bannerUrl"),
            logoUrl = str("logoUrl"),
            internshipSlots = num("internshipSlots", 0).toInt(),
            benefits = Company.parseBenefits(data["benefits"]),
            workDays = workDays,
            startTime = str("startTime")
                .ifBlank { workSchedule[firstActive]?.start.orEmpty() }
                .ifBlank { "08:00" },
            endTime = str("endTime")
                .ifBlank { workSchedule[firstActive]?.end.orEmpty() }
                .ifBlank { "17:00" },
            workSchedule = workSchedule,
            location = data["location"] as? com.google.firebase.firestore.GeoPoint,
            radiusMeters = num("radiusMeters", 100.0).toDouble(),
            verified = data["verified"] as? Boolean ?: true,
            // Dokumen lama (tanpa field ini) dianggap kerja sama masih aktif.
            partnershipActive = data["partnershipActive"] as? Boolean ?: true
        )
    }

    fun signOut() {
        auth.signOut()
    }

    fun currentUid(): String? = auth.currentUser?.uid

    // ===================== Lupa kata sandi (OTP email) =====================

    /**
     * Cari akun berdasarkan email — dipakai validasi lupa kata sandi.
     * Email disimpan apa adanya saat registrasi, jadi dicoba versi apa adanya
     * lalu huruf kecil. Berlaku untuk semua peran (mahasiswa/mentor/prodi).
     */
    suspend fun findUserByEmail(email: String): SixternUser? {
        val raw = email.trim()
        if (raw.isBlank()) return null
        val candidates = listOf(raw, raw.lowercase()).distinct()
        for (candidate in candidates) {
            val snapshot = firestore.collection(SixternUser.COLLECTION)
                .whereEqualTo("email", candidate)
                .limit(1)
                .get()
                .await()
            val user = snapshot.documents.firstOrNull()
                ?.toObject(SixternUser::class.java)
            if (user != null) return user
        }
        return null
    }

    /**
     * Simpan OTP baru untuk email tersebut (kode disimpan sebagai hash).
     * @return sisa jeda (milidetik) bila masih dalam masa cooldown; 0 = tersimpan.
     */
    suspend fun savePasswordResetOtp(email: String, code: String): Long {
        val ref = firestore.collection(PasswordReset.COLLECTION).document(resetDocId(email))
        val now = System.currentTimeMillis()
        val snapshot = try {
            ref.get().await()
        } catch (e: Exception) {
            null
        }
        if (snapshot != null && snapshot.exists()) {
            val createdAt = snapshot.getLong("createdAt") ?: 0L
            val elapsed = now - createdAt
            if (elapsed in 0 until PasswordReset.RESEND_COOLDOWN_MILLIS) {
                return PasswordReset.RESEND_COOLDOWN_MILLIS - elapsed
            }
        }
        ref.set(
            mapOf(
                "email" to email.trim(),
                "codeHash" to sha256(code),
                "createdAt" to now,
                "expiresAt" to now + PasswordReset.TTL_MILLIS,
                "attempts" to 0,
                "verified" to false
            )
        ).await()
        return 0L
    }

    /**
     * Cocokkan kode OTP: harus belum kedaluwarsa, belum melewati batas
     * percobaan, dan hash-nya sama. Setiap percobaan dihitung.
     */
    suspend fun verifyPasswordResetOtp(email: String, code: String): Boolean {
        val ref = firestore.collection(PasswordReset.COLLECTION).document(resetDocId(email))
        val snapshot = try {
            ref.get().await()
        } catch (e: Exception) {
            return false
        }
        if (!snapshot.exists()) return false
        val attempts = snapshot.getLong("attempts") ?: 0L
        if (attempts >= PasswordReset.MAX_ATTEMPTS) return false
        val expiresAt = snapshot.getLong("expiresAt") ?: 0L
        val storedHash = snapshot.getString("codeHash").orEmpty()
        val matches = System.currentTimeMillis() <= expiresAt &&
            storedHash.isNotBlank() &&
            storedHash == sha256(code)
        ref.update("attempts", FieldValue.increment(1)).await()
        if (matches) ref.update("verified", true).await()
        return matches
    }

    /** Email reset sandi resmi Firebase (langkah akhir setelah OTP terverifikasi). */
    suspend fun sendPasswordResetEmail(email: String) {
        auth.sendPasswordResetEmail(email.trim()).await()
    }

    /** Hapus dokumen OTP setelah dipakai agar tidak bisa dipakai ulang. */
    suspend fun clearPasswordReset(email: String) {
        try {
            firestore.collection(PasswordReset.COLLECTION)
                .document(resetDocId(email)).delete().await()
        } catch (e: Exception) {
            // Gagal hapus tidak boleh menggagalkan alur reset.
        }
    }

    private fun resetDocId(email: String): String = email.trim().lowercase()

    private fun sha256(value: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }
}
