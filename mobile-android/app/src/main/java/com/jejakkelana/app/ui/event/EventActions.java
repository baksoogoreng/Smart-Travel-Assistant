package com.jejakkelana.app.ui.event;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointForward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.jejakkelana.app.R;
import com.jejakkelana.app.data.Prefs;
import com.jejakkelana.app.data.model.Event;
import com.jejakkelana.app.data.remote.Api;
import com.jejakkelana.app.data.remote.ApiClient;
import com.jejakkelana.app.data.remote.dto.Dto;
import com.jejakkelana.app.data.repository.Fs;
import com.jejakkelana.app.notification.Topics;
import com.jejakkelana.app.service.LocationShareService;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.util.Fmt;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

/** Aksi Event lewat API: perpanjang, akhiri, hapus, keluar, bagikan undangan (F2, F13). */
public final class EventActions {

    private EventActions() {
    }

    public static String inviteLink(String code) {
        return "jejakkelana://join/" + code;
    }

    public static void shareInvite(Context c, Event e) {
        if (e == null || e.inviteCode == null) return;
        String text = c.getString(R.string.invite_share_text, e.name, e.inviteCode, inviteLink(e.inviteCode));
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
        c.startActivity(Intent.createChooser(send, c.getString(R.string.invite_share_title)));
    }

    public static void copyCode(Context c, Event e) {
        ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null && e != null) {
            cm.setPrimaryClip(ClipData.newPlainText("code", e.inviteCode));
            Ui.toast(c, R.string.invite_copied);
        }
    }

    /** Perpanjang: pilih tanggal selesai baru (lebih lambat dari sekarang). */
    public static void extend(AppCompatActivity a, EventViewModel vm) {
        Event e = vm.currentEvent();
        if (e == null || e.isArchived() || !vm.isOrganizer()) return;
        long minMillis = e.endDate().plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
        MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText(R.string.extend_title)
                .setSelection(minMillis)
                .setCalendarConstraints(new CalendarConstraints.Builder()
                        .setStart(minMillis)
                        .setValidator(DateValidatorPointForward.from(minMillis)).build())
                .build();
        picker.addOnPositiveButtonClickListener(sel -> {
            if (sel == null) return;
            LocalDate d = Instant.ofEpochMilli(sel).atZone(ZoneOffset.UTC).toLocalDate();
            Api.call(ApiClient.get().extendEvent(e.id, new Dto.ExtendEventIn(d.toString())),
                    out -> Ui.toast(a, a.getString(R.string.extend_done, Fmt.dateMedium(a, d))),
                    err -> Ui.error(a, err));
        });
        picker.addOnNegativeButtonClickListener(v -> Prefs.dismissExtendReminder(a, e.id, e.endDate().toString()));
        picker.show(a.getSupportFragmentManager(), "extend");
    }

    public static void end(AppCompatActivity a, EventViewModel vm) {
        Event e = vm.currentEvent();
        if (e == null) return;
        new MaterialAlertDialogBuilder(a)
                .setTitle(R.string.end_title)
                .setMessage(R.string.end_message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.end_confirm, (d, w) ->
                        Api.call(ApiClient.get().endEvent(e.id), out -> Ui.toast(a, R.string.end_done), err -> Ui.error(a, err)))
                .show();
    }

    public static void delete(AppCompatActivity a, EventViewModel vm) {
        Event e = vm.currentEvent();
        if (e == null) return;
        new MaterialAlertDialogBuilder(a)
                .setTitle(R.string.delete_event_title)
                .setMessage(a.getString(R.string.delete_event_message, e.name))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (d, w) ->
                        Api.call(ApiClient.get().deleteEvent(e.id), out -> {
                            Topics.unsubscribe(e.id);
                            LocationShareService.stopForEvent(a, e.id);
                            a.finish();
                        }, err -> Ui.error(a, err)))
                .show();
    }

    public static void leave(AppCompatActivity a, EventViewModel vm) {
        Event e = vm.currentEvent();
        if (e == null) return;
        new MaterialAlertDialogBuilder(a)
                .setTitle(R.string.leave_title)
                .setMessage(a.getString(R.string.leave_message, e.name))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.leave_confirm, (d, w) ->
                        Api.call(ApiClient.get().removeMember(e.id, Fs.uid()), out -> {
                            Topics.unsubscribe(e.id);
                            LocationShareService.stopForEvent(a, e.id);
                            a.finish();
                        }, err -> Ui.error(a, err)))
                .show();
    }

    public static void kick(AppCompatActivity a, String eventId, String uid, String name) {
        new MaterialAlertDialogBuilder(a)
                .setTitle(R.string.kick_title)
                .setMessage(a.getString(R.string.kick_message, name))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.kick_confirm, (d, w) ->
                        Api.call(ApiClient.get().removeMember(eventId, uid), out -> Ui.toast(a, R.string.kick_done),
                                err -> Ui.error(a, err)))
                .show();
    }
}
