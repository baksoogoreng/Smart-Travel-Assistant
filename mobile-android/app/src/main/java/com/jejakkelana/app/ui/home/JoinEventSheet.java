package com.jejakkelana.app.ui.home;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.jejakkelana.app.R;
import com.jejakkelana.app.data.remote.Api;
import com.jejakkelana.app.data.remote.ApiClient;
import com.jejakkelana.app.data.remote.dto.Dto;
import com.jejakkelana.app.databinding.SheetJoinEventBinding;
import com.jejakkelana.app.notification.Topics;
import com.jejakkelana.app.ui.common.ErrorText;
import com.jejakkelana.app.ui.event.EventHubActivity;

/** Gabung Event dengan kode 6 karakter atau dari link undangan (POST /events/join). */
public class JoinEventSheet extends BottomSheetDialogFragment {

    private static final String ARG_CODE = "code";
    private SheetJoinEventBinding b;

    public static JoinEventSheet newInstance(@Nullable String code) {
        JoinEventSheet s = new JoinEventSheet();
        Bundle args = new Bundle();
        args.putString(ARG_CODE, code);
        s.setArguments(args);
        return s;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        b = SheetJoinEventBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        String code = getArguments() == null ? null : getArguments().getString(ARG_CODE);
        if (code != null) b.code.setText(code.toUpperCase());
        b.submit.setOnClickListener(v -> submit());
    }

    private void submit() {
        String code = b.code.getText() == null ? "" : b.code.getText().toString().trim();
        if (code.length() < 6) {
            b.codeLayout.setError(getString(R.string.join_error_code));
            return;
        }
        b.submit.setEnabled(false);
        Api.call(ApiClient.get().joinEvent(new Dto.JoinEventIn(code)), out -> {
            Topics.subscribe(out.event.id);
            if (getActivity() != null) {
                startActivity(EventHubActivity.intent(getActivity(), out.event.id, -1));
            }
            dismissAllowingStateLoss();
        }, err -> {
            b.submit.setEnabled(true);
            if (getContext() == null) return;
            b.codeLayout.setError(err.httpStatus == 410 ? getString(R.string.join_error_archived) : ErrorText.of(getContext(), err));
        });
    }
}
