package com.calgary.organizers.organizersapp.service.eventsource.luma;

import biweekly.Biweekly;
import com.calgary.organizers.organizersapp.domain.Event;
import com.calgary.organizers.organizersapp.enums.EventSource;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class LumaCalendarClient {

    private static final Pattern PAGE_DATA = Pattern.compile(
        "<script\\b[^>]*\\bid=[\"']__NEXT_DATA__[\"'][^>]*>(.*?)</script>",
        Pattern.DOTALL
    );
    private static final Pattern LINK = Pattern.compile("https://(?:luma\\.com|lu\\.ma)/[A-Za-z0-9/_-]+");
    private final ObjectMapper mapper;
    private final HttpClient http = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5))
        .followRedirects(HttpClient.Redirect.NEVER)
        .build();
    private final Map<String, Cached> cache = new HashMap<>();

    public LumaCalendarClient(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    public static String slug(String organizerId) {
        if (organizerId == null || !organizerId.matches("luma:[A-Za-z0-9][A-Za-z0-9._-]{0,149}")) throw invalid(
            "Invalid Luma calendar identifier"
        );
        return organizerId.substring(5);
    }

    public static String organizerId(String url) {
        try {
            URI uri = URI.create(url.trim());
            if (
                !Set.of("https", "http").contains(uri.getScheme()) ||
                uri.getHost() == null ||
                !Set.of("luma.com", "www.luma.com", "lu.ma", "www.lu.ma").contains(uri.getHost().toLowerCase(Locale.ROOT)) ||
                uri.getUserInfo() != null ||
                uri.getPort() != -1 ||
                !uri.getPath().matches("/[A-Za-z0-9][A-Za-z0-9._-]{0,149}/?")
            ) {
                throw invalid("Use a public Luma calendar page, not an individual event or subscription URL");
            }
            String id = "luma:" + uri.getPath().replaceAll("^/|/$", "");
            slug(id);
            return id;
        } catch (IllegalArgumentException e) {
            throw invalid("Invalid Luma calendar URL");
        }
    }

    public synchronized Snapshot fetch(String organizerId) {
        String slug = slug(organizerId);
        Cached cached = cache.get(organizerId);
        if (cached != null && cached.expires().isAfter(Instant.now())) return cached.snapshot();
        try {
            if (slug.matches("cal-[A-Za-z0-9]+")) {
                Snapshot snapshot = parseFeed(get("https://api.luma.com/ics/get?entity=calendar&id=" + slug), organizerId, null);
                cache.put(organizerId, new Cached(snapshot, Instant.now().plus(Duration.ofMinutes(15))));
                return snapshot;
            }
            var match = PAGE_DATA.matcher(get("https://luma.com/" + slug));
            if (!match.find()) throw invalid("Luma calendar data is unavailable");
            var data = mapper.readTree(match.group(1)).at("/props/pageProps/initialData");
            var calendar = data.at("/data/calendar");
            if (!"calendar".equals(data.path("kind").asText()) || !"public".equals(calendar.path("access_level").asText())) {
                throw invalid("Use a public Luma calendar, not an individual event");
            }
            String id = calendar.path("api_id").asText();
            String name = calendar.path("name").asText();
            if (!id.matches("cal-[A-Za-z0-9]+") || name.isBlank()) throw invalid("Luma calendar details are missing");
            Snapshot snapshot = parseFeed(get("https://api.luma.com/ics/get?entity=calendar&id=" + id), "luma:" + id, name);
            cache.entrySet().removeIf(entry -> entry.getValue().expires().isBefore(Instant.now()));
            if (cache.size() >= 200) cache.clear();
            cache.put(organizerId, new Cached(snapshot, Instant.now().plus(Duration.ofMinutes(15))));
            cache.put("luma:" + id, new Cached(snapshot, Instant.now().plus(Duration.ofMinutes(15))));
            return snapshot;
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw invalid("Could not read the public Luma calendar. Please try again later.");
        }
    }

    private String get(String url) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofSeconds(12))
            .header("User-Agent", "TechEventsInCalgary/1.0 (public calendar import)")
            .GET()
            .build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200 || response.body().length() > 5_000_000) throw invalid("Luma calendar is unavailable");
        return response.body();
    }

    Snapshot parseFeed(String feed, String organizerId, String name) {
        slug(organizerId);
        if (feed == null || !feed.strip().startsWith("BEGIN:VCALENDAR") || !feed.strip().endsWith("END:VCALENDAR")) throw invalid(
            "Invalid Luma calendar feed"
        );
        var calendar = Biweekly.parse(feed).first();
        if (calendar == null) throw invalid("Invalid Luma calendar feed");
        if (name == null) {
            var property = calendar.getExperimentalProperty("X-WR-CALNAME");
            name = property == null ? "Luma community" : property.getValue();
        }
        Map<String, Event> events = new LinkedHashMap<>();
        Set<String> cancelled = new HashSet<>();
        for (var item : calendar.getEvents()) {
            if (item.getUid() == null || item.getUid().getValue().isBlank()) throw invalid("An event is missing its identifier");
            String uid = item.getUid().getValue();
            if (item.getStatus() != null && "CANCELLED".equalsIgnoreCase(item.getStatus().getValue())) {
                cancelled.add(uid);
                continue;
            }
            if (item.getDateStart() == null || item.getSummary() == null || item.getRecurrenceRule() != null) throw invalid(
                "Unsupported Luma event data"
            );
            String description = item.getDescription() == null ? "" : item.getDescription().getValue();
            String location = item.getLocation() == null ? "" : item.getLocation().getValue();
            String url = item.getUrl() == null ? null : safeUrl(item.getUrl().getValue());
            if (url == null) url = safeUrl(location);
            if (url == null) {
                var link = LINK.matcher(description);
                if (link.find()) url = link.group();
            }
            if (url == null) throw invalid("A Luma event is missing its RSVP link");
            Event event = new Event();
            event.setEventId(uid);
            event.setOrganizerId(organizerId);
            event.setEventSource(EventSource.LUMA);
            event.setEventGroupDisplayName(shortText(name));
            event.setEventTitle(shortText(item.getSummary().getValue()));
            event.setEvent_date(item.getDateStart().getValue().toInstant().atZone(ZoneOffset.UTC));
            event.setEvent_description(shortText(description));
            event.setEvent_location(shortText(safeUrl(location) == null && !location.isBlank() ? location : "See event page for location"));
            event.setEvent_url(url);
            event.setDynamic(true);
            events.put(uid, event);
        }
        cancelled.forEach(events::remove);
        return new Snapshot(name, List.copyOf(events.values()), Set.copyOf(cancelled), organizerId);
    }

    private static String safeUrl(String value) {
        if (value == null || value.length() > 512) return null;
        try {
            var uri = URI.create(value);
            return Set.of("http", "https").contains(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null ? value : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String shortText(String text) {
        return text.length() > 255 ? text.substring(0, 255) : text;
    }

    private static ResponseStatusException invalid(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    public record Snapshot(String name, List<Event> events, Set<String> cancelledIds, String organizerId) {
        public Snapshot(String name, List<Event> events, Set<String> cancelledIds) {
            this(name, events, cancelledIds, null);
        }
    }

    private record Cached(Snapshot snapshot, Instant expires) {}
}
