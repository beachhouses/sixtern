package com.example.sixtern.data.model

/**
 * Identitas kampus & prodi — dikelola role prodi (pemilik aplikasi).
 * Disimpan sebagai satu dokumen `campus/info` di Firestore.
 */
data class CampusInfo(
    val campusName: String = "",
    val prodiName: String = "",
    val faculty: String = "",
    val address: String = "",
    val website: String = "",
    val description: String = "",
    /** Logo kampus, Base64 kecil (data URI) — pola yang sama dengan logo perusahaan. */
    val logoUrl: String = "",
    /**
     * Standar capaian kompetensi yang ditambah prodi, mis. "Keterampilan Teknis
     * & UI/UX", "Komunikasi dan Kolaborasi Tim". Mentor mengisi persen tiap
     * item ini di form penilaian peserta.
     */
    val competencies: List<String> = emptyList(),
) {
    companion object {
        const val COLLECTION = "campus"
        const val DOC_ID = "info"
    }
}
