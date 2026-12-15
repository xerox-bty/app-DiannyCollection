package com.example.mobile.util

import android.content.Context
import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.example.mobile.BaseActivity
import com.example.mobile.R
import com.example.mobile.data.model.Pelanggan
import com.example.mobile.data.repository.LocalOrderRepository
import com.example.mobile.databinding.DialogFlagFraudCustomerBinding
import com.google.android.material.bottomsheet.BottomSheetDialog

object CustomerFlagBottomSheetHelper {

    fun show(
        context: Context,
        customerId: Long?,
        buyerName: String,
        buyerPhone: String,
        existingNote: String? = null,
        prefillReason: String? = null,
        isUpdateMode: Boolean = false,
        onSaved: (Pelanggan) -> Unit
    ) {
        val dialog = BottomSheetDialog(context)
        val sheet = DialogFlagFraudCustomerBinding.inflate(LayoutInflater.from(context))
        dialog.setContentView(sheet.root)
        BaseActivity.enableTapOutsideDismissKeyboard(dialog, sheet.root)

        sheet.tvFlagSheetTitle.text = if (isUpdateMode) {
            "Ubah Catatan Pelanggan"
        } else {
            "Tandai Terindikasi Penipu"
        }
        val displayPhone = PhoneWhatsAppUtils.formatDisplayPhone(buyerPhone)
        sheet.tvFlagSheetCustomer.text = "$buyerName · $displayPhone"

        val initialNote = prefillReason?.trim().takeUnless { it.isNullOrEmpty() }
            ?: existingNote?.trim().orEmpty()
        if (initialNote.isNotEmpty()) {
            sheet.etFraudReasonNote.setText(initialNote)
            sheet.etFraudReasonNote.setSelection(initialNote.length)
        }

        val pills = listOf(
            sheet.pillReasonNoResponse to "Tidak Merespons WA",
            sheet.pillReasonBlocked to "Blokir Toko",
            sheet.pillReasonRepeatedCancel to "Batal Sepihak Berkali-kali"
        )

        fun highlightSelectedPill(selectedText: String) {
            val redBg = ContextCompat.getColor(context, R.color.status_red_bg)
            val redText = ContextCompat.getColor(context, R.color.status_red)
            val primaryText = ContextCompat.getColor(context, R.color.text_primary)

            pills.forEach { (pillView, label) ->
                val active = selectedText.contains(label, ignoreCase = true)
                if (active) {
                    pillView.setBackgroundResource(R.drawable.bg_pill_badge)
                    pillView.backgroundTintList = ColorStateList.valueOf(redBg)
                    pillView.setTextColor(redText)
                } else {
                    pillView.setBackgroundResource(R.drawable.bg_chip_inactive)
                    pillView.backgroundTintList = null
                    pillView.setTextColor(primaryText)
                }
            }
        }

        highlightSelectedPill(initialNote)

        pills.forEach { (pillView: TextView, label: String) ->
            pillView.setOnClickListener {
                val current = sheet.etFraudReasonNote.text?.toString()?.trim().orEmpty()
                val next = when {
                    current.isEmpty() -> label
                    current.contains(label, ignoreCase = true) -> current
                    else -> "$current; $label"
                }
                sheet.etFraudReasonNote.setText(next)
                sheet.etFraudReasonNote.setSelection(next.length)
                highlightSelectedPill(next)
            }
        }

        sheet.btnCloseFlagSheet.setOnClickListener { dialog.dismiss() }

        sheet.btnSubmitFlagFraud.setOnClickListener {
            val finalNote = sheet.etFraudReasonNote.text?.toString()?.trim().orEmpty()
            if (finalNote.isEmpty()) {
                Toast.makeText(context, "Pilih alasan cepat atau tulis catatan singkat.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            LocalOrderRepository.getInstance().markCustomerSuspectedFraud(
                customerId = customerId,
                buyerName = buyerName,
                buyerPhone = buyerPhone,
                note = finalNote
            ).onSuccess { updated ->
                Toast.makeText(context, "${updated.namaPelanggan} ditandai sebagai terindikasi penipu.", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
                onSaved(updated)
            }.onFailure { err ->
                Toast.makeText(context, err.message ?: "Gagal menyimpan penandaan pelanggan.", Toast.LENGTH_LONG).show()
            }
        }

        dialog.show()
    }
}
