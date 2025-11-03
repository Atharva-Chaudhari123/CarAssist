package com.example.carassist;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
public class CalendarEvent {
    private String title;
    private Date startTime;
    private Date endTime;
    private String location;
    private String description;

    public CalendarEvent(String title, Date startTime, Date endTime, String location, String description) {
        this.title = title;
        this.startTime = startTime;
        this.endTime = endTime;
        this.location = location;
        this.description = description;
    }

    // Getters
    public String getTitle() { return title; }
    public Date getStartTime() { return startTime; }
    public Date getEndTime() { return endTime; }
    public String getLocation() { return location; }

    /**
     * Format event for voice response
     */
    public String toVoiceFormat() {
        SimpleDateFormat timeFormat = new SimpleDateFormat("h:mm a", Locale.US);

        StringBuilder sb = new StringBuilder();
        sb.append(title);

        if (startTime != null) {
            sb.append(" at ").append(timeFormat.format(startTime));
        }

        if (location != null && !location.isEmpty()) {
            sb.append(" in ").append(location);
        }

        return sb.toString();
    }

    /**
     * Get time range for display
     */
    public String getTimeRange() {
        if (startTime == null) return "";

        SimpleDateFormat timeFormat = new SimpleDateFormat("h:mm a", Locale.US);
        if (endTime != null) {
            return timeFormat.format(startTime) + " - " + timeFormat.format(endTime);
        } else {
            return "at " + timeFormat.format(startTime);
        }
    }
}