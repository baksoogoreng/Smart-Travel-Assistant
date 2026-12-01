package com.jejakkelana.app.service;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import java.util.ArrayList;
import java.util.List;

/** Status tracking live (diamati layar Aktivitas). */
public final class TrackingState {

    public String eventId;
    public boolean tracking;
    public long steps;
    /** Langkah hari ini di Event ini (aktivitas sebelumnya + sesi ini), untuk milestone. */
    public long dailySteps;
    public double distanceM;
    public long durationSec;
    public boolean estimated;
    public List<double[]> points = new ArrayList<>();

    private static final MutableLiveData<TrackingState> LIVE = new MutableLiveData<>(new TrackingState());

    public static LiveData<TrackingState> live() {
        return LIVE;
    }

    public static TrackingState current() {
        TrackingState s = LIVE.getValue();
        return s == null ? new TrackingState() : s;
    }

    static void post(TrackingState s) {
        LIVE.postValue(s);
    }

    TrackingState copy() {
        TrackingState t = new TrackingState();
        t.eventId = eventId;
        t.tracking = tracking;
        t.steps = steps;
        t.dailySteps = dailySteps;
        t.distanceM = distanceM;
        t.durationSec = durationSec;
        t.estimated = estimated;
        t.points = new ArrayList<>(points);
        return t;
    }
}
