package com.dhst.autostep.data;

import androidx.annotation.NonNull;
import androidx.room.*;
import java.util.List;

@Database(entities = {TaskDatabase.Record.class, TaskDatabase.State.class},
        version = 1, exportSchema = false)
public abstract class TaskDatabase extends RoomDatabase {
    public abstract Tasks tasks();

    // Keep the original task JSON, including ordered steps and photo paths.
    @Entity(tableName = "tasks")
    public static class Record {
        @PrimaryKey @NonNull public String id;
        public long position;
        @NonNull public String payload;

        public Record(@NonNull String id, long position, @NonNull String payload) {
            this.id = id;
            this.position = position;
            this.payload = payload;
        }
    }

    @Entity(tableName = "migration_state")
    public static class State {
        @PrimaryKey public int version = 1;
    }

    @Dao
    public interface Tasks {
        @Query("SELECT * FROM tasks ORDER BY position DESC")
        List<Record> all();

        @Insert(onConflict = OnConflictStrategy.REPLACE)
        void put(Record record);

        @Query("DELETE FROM tasks WHERE id = :id")
        void delete(String id);

        @Query("DELETE FROM tasks")
        void clear();

        @Query("SELECT EXISTS(SELECT 1 FROM migration_state WHERE version = 1)")
        boolean imported();

        @Insert
        void markImported(State state);
    }
}
