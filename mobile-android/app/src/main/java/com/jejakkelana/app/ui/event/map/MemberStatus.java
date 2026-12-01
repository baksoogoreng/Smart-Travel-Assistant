package com.jejakkelana.app.ui.event.map;

import android.content.Context;

import com.jejakkelana.app.R;
import com.jejakkelana.app.data.model.FreeTimeSession;
import com.jejakkelana.app.data.model.Member;
import com.jejakkelana.app.data.model.MemberLocation;
import com.jejakkelana.app.ui.event.EventViewModel;
import com.jejakkelana.app.util.Fmt;
import com.jejakkelana.app.util.Geo;

import java.util.ArrayList;
import java.util.List;

/** Menghitung status tiap anggota dari lokasi live + check-in free time (dipakai Peta & Anggota). */
public final class MemberStatus {

    private MemberStatus() {
    }

    public static List<MemberStatusAdapter.Row> build(Context c, EventViewModel vm) {
        List<MemberStatusAdapter.Row> rows = new ArrayList<>();
        List<Member> members = vm.members().getValue();
        if (members == null) return rows;
        FreeTimeSession s = vm.runningFreeTime();
        for (Member m : members) {
            MemberStatusAdapter.Row r = new MemberStatusAdapter.Row();
            r.uid = m.uid;
            r.phone = m.phone;
            r.organizer = m.isOrganizer();
            MemberLocation loc = vm.locationOf(m.uid);
            boolean live = loc != null && loc.isLive();
            String ago = loc == null ? null : Fmt.ago(c, loc.ageSeconds());
            if (s != null && !m.isOrganizer() && vm.hasReturned(m.uid)) {
                r.status = MemberStatusAdapter.RETURNED;
                r.detail = c.getString(R.string.status_detail_returned);
            } else if (!live) {
                r.status = MemberStatusAdapter.OFFLINE;
                r.detail = loc == null ? c.getString(R.string.status_detail_never)
                        : c.getString(R.string.status_detail_last, ago);
            } else if (s != null) {
                double d = Geo.distanceM(loc.lat, loc.lng, s.meetingLat, s.meetingLng);
                boolean outside = s.radiusM != null && d > s.radiusM;
                r.status = outside ? MemberStatusAdapter.OUTSIDE : MemberStatusAdapter.INSIDE;
                r.detail = c.getString(R.string.status_detail_distance, Fmt.distance(c, d), ago);
            } else {
                r.status = MemberStatusAdapter.LIVE;
                r.detail = c.getString(R.string.status_detail_live, ago);
            }
            rows.add(r);
        }
        // urutan: di luar area, lokasi mati, dalam area/live, sudah kembali
        rows.sort((a, b) -> Integer.compare(a.status, b.status));
        return rows;
    }
}
