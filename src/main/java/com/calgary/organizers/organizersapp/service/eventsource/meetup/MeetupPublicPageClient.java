package com.calgary.organizers.organizersapp.service.eventsource.meetup;

import com.calgary.organizers.organizersapp.domain.Event;
import com.calgary.organizers.organizersapp.enums.EventSource;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.regex.Pattern;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

/** Reads only the data included in anonymous public group event pages. */
@Component
public class MeetupPublicPageClient {

    private static final Logger LOG = LoggerFactory.getLogger(MeetupPublicPageClient.class);
    private static final Pattern NEXT_DATA = Pattern.compile(
        "<script\\b[^>]*\\bid\\s*=\\s*[\"']__NEXT_DATA__[\"'][^>]*>(.*?)</script\\s*>",
        Pattern.DOTALL | Pattern.CASE_INSENSITIVE
    );
    private final ObjectMapper mapper;
    private final RestTemplate http;

    public MeetupPublicPageClient(ObjectMapper mapper) {
        this.mapper = mapper;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(20));
        this.http = new RestTemplate(factory);
    }

    public static String validateSlug(String slug) {
        if (slug == null || !slug.matches("[A-Za-z0-9][A-Za-z0-9_-]{0,199}")) {
            throw new IllegalArgumentException("Invalid Meetup group name");
        }
        return slug;
    }

    public Snapshot fetch(String slug) {
        validateSlug(slug);
        HttpHeaders headers = new HttpHeaders();
        headers.setAccept(List.of(MediaType.TEXT_HTML));
        headers.set(HttpHeaders.USER_AGENT, "TechEventsInCalgary/1.0 (public event calendar)");
        var response = http.exchange(
            "https://www.meetup.com/" + slug + "/events/",
            HttpMethod.GET,
            new HttpEntity<>(headers),
            String.class
        );
        return parse(response.getBody(), slug);
    }

    Snapshot parse(String html, String slug) {
        validateSlug(slug);
        var match = NEXT_DATA.matcher(html == null ? "" : html);
        if (!match.find()) throw invalidPage("Public event data is unavailable");
        final JsonNode cache;
        try {
            cache = mapper.readTree(match.group(1)).at("/props/pageProps/__APOLLO_STATE__");
        } catch (JsonProcessingException e) {
            throw invalidPage("Public event data is malformed");
        }
        JsonNode group = null;
        for (JsonNode entry : cache) {
            if ("Group".equals(entry.path("__typename").asText()) && slug.equalsIgnoreCase(entry.path("urlname").asText())) {
                group = entry;
                break;
            }
        }
        // Meetup keeps old URLs working after a rename. Resolve the requested URL's
        // primary group rather than accepting unrelated groups in the page cache.
        if (group == null) {
            String queryKey = "groupByUrlname:{\"urlname\":\"" + slug + "\"}";
            JsonNode primary = resolve(cache, cache.path("ROOT_QUERY").path(queryKey));
            if ("Group".equals(primary.path("__typename").asText())) group = primary;
        }
        if (group == null || !group.has("isPrivate") || group.path("isPrivate").asBoolean(true)) {
            throw invalidPage("A public Meetup group is required");
        }
        required(group, "name");
        Map<String, Event> events = new LinkedHashMap<>();
        Set<String> cancelled = new HashSet<>();
        boolean foundConnection = false;
        var fields = group.fields();
        var startOfMonth = ZonedDateTime.now().withDayOfMonth(1).truncatedTo(ChronoUnit.DAYS);
        while (fields.hasNext()) {
            var field = fields.next();
            if (!field.getKey().startsWith("events(") || !field.getValue().path("edges").isArray()) continue;
            foundConnection = true;
            var connection = field.getValue();
            if (connection.path("pageInfo").path("hasNextPage").asBoolean()) {
                LOG.debug("Meetup public page for {} contains a partial event list; unseen events will be retained", slug);
            }
            for (JsonNode edge : connection.path("edges")) {
                JsonNode node = resolve(cache, edge.path("node"));
                String id = required(node, "id");
                String status = required(node, "status");
                if ("CANCELLED".equals(status)) {
                    cancelled.add(id);
                    continue;
                }
                if (!Set.of("ACTIVE", "PAST").contains(status)) continue;
                ZonedDateTime date = ZonedDateTime.parse(required(node, "dateTime"));
                if (date.isBefore(startOfMonth)) continue;
                Event event = new Event();
                event.setEventId(id);
                event.setOrganizerId(slug);
                event.setEventGroupDisplayName(group.path("name").asText());
                event.setEventTitle(required(node, "title"));
                event.setEvent_description(StringUtils.left(node.path("description").asText(""), 255));
                event.setEvent_date(date);
                event.setEvent_url("https://www.meetup.com/" + validateSlug(required(group, "urlname")) + "/events/" + id + "/");
                event.setEvent_location(resolve(cache, node.path("venue")).path("address").asText(""));
                event.setEventSource(EventSource.MEET_UP);
                event.setDynamic(true);
                events.put(id, event);
            }
        }
        if (!foundConnection) throw invalidPage("Public group event list is missing");
        cancelled.forEach(events::remove);
        // Preserve the existing domain-validator contract using public group metadata.
        ObjectNode metadata = mapper.createObjectNode();
        ObjectNode normalized = metadata.putObject("data").putObject("groupByUrlname");
        normalized.put("id", group.path("id").asText());
        normalized.put("name", group.path("name").asText());
        normalized.put("city", group.path("city").asText());
        normalized.set("topicCategory", resolve(cache, group.path("topicCategory")));
        var topics = normalized.putArray("topics");
        for (JsonNode topic : group.path("activeTopics")) topics.add(resolve(cache, topic));
        return new Snapshot(new ArrayList<>(events.values()), cancelled, metadata);
    }

    private JsonNode resolve(JsonNode cache, JsonNode node) {
        return node.has("__ref") ? cache.path(node.path("__ref").asText()) : node;
    }

    private String required(JsonNode node, String field) {
        String value = node.path(field).asText("");
        if (value.isBlank()) throw invalidPage("Missing " + field + " in public Meetup data");
        return value;
    }

    private IllegalStateException invalidPage(String message) {
        return new IllegalStateException(message + "; existing events have not been removed");
    }

    public record Snapshot(List<Event> events, Set<String> cancelledIds, JsonNode validationData) {}
}
