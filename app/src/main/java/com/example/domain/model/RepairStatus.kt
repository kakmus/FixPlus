package com.example.domain.model

enum class RepairStatus(val label: String) {
    ANTRI("Antri"),
    DIAGNOSA("Diagnosa"),
    KONFIRMASI("Konfirmasi"),
    DISETUJUI("Disetujui Pelanggan"),
    DIKERJAKAN("Dikerjakan"),
    MENUNGGU_SPAREPART("Menunggu Sparepart"),
    SELESAI("Selesai"),
    DIAMBIL("Diambil"),
    DIBATALKAN("Dibatalkan Pelanggan"),
    TIDAK_BISA("Tidak Bisa");

    val next: RepairStatus? get() = when (this) {
        ANTRI -> DIAGNOSA
        DIAGNOSA -> KONFIRMASI
        KONFIRMASI -> DISETUJUI
        DISETUJUI -> DIKERJAKAN
        DIKERJAKAN, MENUNGGU_SPAREPART -> SELESAI
        SELESAI -> DIAMBIL
        else -> null
    }

    val isFinal: Boolean get() = next == null
}
