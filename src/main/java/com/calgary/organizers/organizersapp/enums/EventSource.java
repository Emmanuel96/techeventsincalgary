package com.calgary.organizers.organizersapp.enums;

public enum EventSource {
    EVENTBRITE("eventbrite"),
    MEET_UP("www.meetup.com"),
    LUMA("luma.com"),
    PLATFORM("platform"),
    OTHER("other");

    private final String host;

    EventSource(String host) {
        this.host = host;
    }

    /**
     * @return the host string associated with this source, or null for OTHER.
     */
    public String getHost() {
        return host;
    }

    public static EventSource fromString(String input) {
        if (input == null) {
            return OTHER;
        }
        String lower = input.toLowerCase();
        if (java.util.Set.of("luma.com", "www.luma.com", "lu.ma", "www.lu.ma").contains(lower)) return LUMA;
        for (EventSource src : values()) {
            if (!src.host.isEmpty() && lower.contains(src.host.toLowerCase())) {
                return src;
            }
        }
        return OTHER;
    }
}
