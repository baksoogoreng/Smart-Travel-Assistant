package com.jejakkelana.app.data.local;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import java.util.List;

@Dao
public interface TrackDao {
    @Insert
    void insert(TrackPoint p);

    @Query("SELECT * FROM track_points WHERE eventId = :eventId ORDER BY time ASC")
    List<TrackPoint> points(String eventId);

    @Query("DELETE FROM track_points WHERE eventId = :eventId")
    void clear(String eventId);
}
