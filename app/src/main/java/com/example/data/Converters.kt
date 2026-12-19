package com.example.data

import androidx.room.TypeConverter
import com.example.domain.model.RepairStatus

class Converters {
    @TypeConverter
    fun fromRepairStatus(status: RepairStatus): String {
        return status.name
    }

    @TypeConverter
    fun toRepairStatus(status: String): RepairStatus {
        return try {
            RepairStatus.valueOf(status)
        } catch (e: IllegalArgumentException) {
            when (status) {
                "Baru", "Antri" -> RepairStatus.ANTRI
                "Diperiksa", "Diagnosa" -> RepairStatus.DIAGNOSA
                "Konfirmasi" -> RepairStatus.KONFIRMASI
                "Disetujui Pelanggan" -> RepairStatus.DISETUJUI
                "Dikerjakan" -> RepairStatus.DIKERJAKAN
                "Menunggu Sparepart" -> RepairStatus.MENUNGGU_SPAREPART
                "Selesai" -> RepairStatus.SELESAI
                "Diambil" -> RepairStatus.DIAMBIL
                "Batal", "Dibatalkan Pelanggan" -> RepairStatus.DIBATALKAN
                "Tidak Bisa" -> RepairStatus.TIDAK_BISA
                else -> RepairStatus.ANTRI
            }
        }
    }

    @TypeConverter
    fun fromPaymentStatus(status: PaymentStatus): String {
        return status.name
    }

    @TypeConverter
    fun toPaymentStatus(status: String): PaymentStatus {
        return try {
            PaymentStatus.valueOf(status)
        } catch (e: Exception) {
            PaymentStatus.LUNAS
        }
    }

    @TypeConverter
    fun fromIjinStatus(status: IjinStatus): String {
        return status.name
    }

    @TypeConverter
    fun toIjinStatus(status: String): IjinStatus {
        return try {
            IjinStatus.valueOf(status.trim().uppercase())
        } catch (e: Exception) {
            IjinStatus.DIAJUKAN
        }
    }

    @TypeConverter
    fun fromJenisLokasiCek(jenis: JenisLokasiCek): String {
        return jenis.name
    }

    @TypeConverter
    fun toJenisLokasiCek(value: String): JenisLokasiCek {
        return try {
            JenisLokasiCek.valueOf(value.trim().uppercase())
        } catch (e: Exception) {
            JenisLokasiCek.MASUK
        }
    }
}

