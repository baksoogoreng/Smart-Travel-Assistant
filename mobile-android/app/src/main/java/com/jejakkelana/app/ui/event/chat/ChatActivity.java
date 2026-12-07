package com.jejakkelana.app.ui.event.chat;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.jejakkelana.app.R;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.ui.event.EventViewModel;

/** Chat Event layar penuh (tanpa wheel), dibuka dari tombol chat melayang di setiap tab. */
public class ChatActivity extends AppCompatActivity {

    private static final String EXTRA_EVENT = "eventId";

    public static Intent intent(Context c, String eventId) {
        return new Intent(c, ChatActivity.class).putExtra(EXTRA_EVENT, eventId);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC); // tombol volume = volume media
        setContentView(R.layout.activity_chat);
        String eventId = getIntent().getStringExtra(EXTRA_EVENT);
        if (eventId == null) {
            finish();
            return;
        }
        EventViewModel vm = new ViewModelProvider(this).get(EventViewModel.class);
        vm.start(eventId);
        vm.removed().observe(this, gone -> {
            if (Boolean.TRUE.equals(gone)) {
                Ui.toast(this, R.string.event_removed);
                finish();
            }
        });
        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.chatContainer, new ChatFragment(), "chat")
                    .commit();
        }
    }
}
