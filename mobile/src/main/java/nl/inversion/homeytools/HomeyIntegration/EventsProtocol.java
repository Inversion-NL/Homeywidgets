package nl.inversion.homeytools.HomeyIntegration;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.google.gson.stream.JsonReader;

import java.io.IOException;
import java.io.StringReader;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Code;

/** Protected phone projection and trigger contract, shared by live and simulated Events. */
public final class EventsProtocol {
    static final int CATALOG_BYTES = 256 * 1024;
    static final long WINDOW_MS = 30_000;
    static final String FEATURE = "events.v1";
    private static final long MAX_INTEGER = 9_007_199_254_740_991L;

    private EventsProtocol() { }

    /** One immutable Event assigned to the current phone. */
    public static final class Event {
        private final String id, name, description;

        Event(String id, String name, String description) {
            this.id = id;
            this.name = name;
            this.description = description;
        }

        public String id() { return id; }
        public String name() { return name; }
        public String description() { return description; }
    }

    static final class Catalog {
        private final long revision;
        private final List<Event> events;

        Catalog(long revision, List<Event> events) {
            this.revision = revision;
            this.events = Collections.unmodifiableList(new ArrayList<>(events));
        }

        long revision() { return revision; }
        List<Event> events() { return events; }
    }

    static final class Trigger {
        final String eventId, messageId, body;
        final long occurredAt, expiresAt;

        Trigger(String eventId, String messageId, long occurredAt, long expiresAt, String body) {
            this.eventId = eventId;
            this.messageId = messageId;
            this.occurredAt = occurredAt;
            this.expiresAt = expiresAt;
            this.body = body;
        }
    }

    static final class Result {
        final Code code;
        final int httpStatus;
        final Catalog catalog;
        final boolean duplicate;
        final long receivedAt;

        Result(Code code, int httpStatus, Catalog catalog, boolean duplicate, long receivedAt) {
            this.code = code;
            this.httpStatus = httpStatus;
            this.catalog = catalog;
            this.duplicate = duplicate;
            this.receivedAt = receivedAt;
        }

        boolean retryable() {
            switch (code) {
                case OFFLINE: case TIMEOUT: case TRANSPORT_LOSS: case RATE_LIMITED: case BUSY: case CAPACITY:
                    return true;
                case HTTP_ERROR:
                    return httpStatus >= 500 && httpStatus < 600;
                default:
                    return false;
            }
        }

        boolean uncertain() {
            switch (code) {
                case OFFLINE: case TIMEOUT: case TRANSPORT_LOSS: case TLS_ERROR:
                case INVALID_RESPONSE: case UPDATE_UNCERTAIN:
                    return true;
                case HTTP_ERROR:
                    return httpStatus >= 500 && httpStatus < 600;
                default:
                    return false;
            }
        }
    }

    static JsonObject tuple(PhoneBindingProtocol.Binding binding) {
        if (binding == null || !HomeyRestClient.phoneId(binding.deviceId)
                || !HomeyRestClient.phoneId(binding.installationId)
                || binding.bindingVersion < 1 || binding.bindingVersion > MAX_INTEGER) throw invalid();
        JsonObject json = new JsonObject();
        json.addProperty("protocolVersion", 1);
        json.addProperty("deviceId", binding.deviceId);
        json.addProperty("installationId", binding.installationId);
        json.addProperty("bindingVersion", binding.bindingVersion);
        return json;
    }

    static Trigger trigger(PhoneBindingProtocol.Binding binding, String eventId, String messageId,
                           long occurredAt, long expiresAt) {
        JsonObject body = tuple(binding);
        if (!HomeyRestClient.phoneId(eventId) || !HomeyRestClient.phoneId(messageId)
                || occurredAt < 1 || expiresAt > MAX_INTEGER
                || expiresAt <= occurredAt || expiresAt - occurredAt > WINDOW_MS) throw invalid();
        body.addProperty("eventId", eventId);
        body.addProperty("messageId", messageId);
        body.addProperty("occurredAt", occurredAt);
        body.addProperty("expiresAt", expiresAt);
        return new Trigger(eventId, messageId, occurredAt, expiresAt, body.toString());
    }

    /** Discovery is scoped to the authenticated app and the already configured Homey. */
    static Code discover(HomeyRestClient.Reply reply, String homey) {
        Code failure = http(reply);
        if (failure != Code.OK) return failure;
        try {
            JsonObject info = object(reply.body);
            if (number(info, "protocolVersion", 1) != 1
                    || !HomeyRestClient.APP_ID.equals(string(info, "appId"))
                    || !homey.equals(string(info, "homeyId"))) return Code.INVALID_RESPONSE;
            boolean found = false;
            for (JsonElement feature : info.getAsJsonArray("features")) {
                if (!feature.isJsonPrimitive() || !feature.getAsJsonPrimitive().isString()) throw invalid();
                found |= FEATURE.equals(feature.getAsString());
            }
            return found ? Code.OK : Code.EVENTS_UNSUPPORTED;
        } catch (IOException | RuntimeException bad) {
            return Code.INVALID_RESPONSE;
        }
    }

    static Result list(HomeyRestClient.Reply reply, PhoneBindingProtocol.Binding binding) {
        return decode(reply, binding, null);
    }

    static Result acknowledgement(HomeyRestClient.Reply reply, PhoneBindingProtocol.Binding binding,
                                  Trigger sent) {
        return decode(reply, binding, sent);
    }

    private static Result decode(HomeyRestClient.Reply reply, PhoneBindingProtocol.Binding binding,
                                 Trigger sent) {
        Code failure = http(reply);
        if (failure != Code.OK) return failure(failure, reply.status);
        try {
            JsonObject json = object(reply.body);
            if (number(json, "protocolVersion", 1) != 1) throw invalid();
            if (!bool(json, "accepted")) {
                exact(json, "protocolVersion", "accepted", "error");
                JsonObject error = json.getAsJsonObject("error");
                exact(error, "code");
                Code code = errorCode(string(error, "code"));
                return failure(code, reply.status);
            }
            checkTuple(json, binding);
            if (sent == null) {
                exact(json, "protocolVersion", "accepted", "deviceId", "installationId",
                        "bindingVersion", "catalogRevision", "events");
                Catalog catalog = catalog(json);
                return new Result(Code.OK, reply.status, catalog, false, 0);
            }
            exact(json, "protocolVersion", "accepted", "deviceId", "installationId", "bindingVersion",
                    "eventId", "messageId", "receivedAt", "duplicate");
            if (!sent.eventId.equals(string(json, "eventId"))
                    || !sent.messageId.equals(string(json, "messageId"))) throw invalid();
            return new Result(Code.OK, reply.status, null, bool(json, "duplicate"), number(json, "receivedAt", 1));
        } catch (IOException | RuntimeException bad) {
            return failure(Code.INVALID_RESPONSE, reply.status);
        }
    }

    static Catalog catalog(JsonObject json) {
        long revision = number(json, "catalogRevision", 0);
        JsonArray rows = json.getAsJsonArray("events");
        if (rows.size() > 100 || revision == 0 && rows.size() != 0) throw invalid();
        List<Event> events = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        Set<String> names = new HashSet<>();
        for (JsonElement row : rows) {
            JsonObject item = row.getAsJsonObject();
            exact(item, "eventId", "name", "description");
            String id = string(item, "eventId");
            if (!HomeyRestClient.phoneId(id) || !ids.add(id)) throw invalid();
            String name = string(item, "name");
            String description = item.get("description").isJsonNull() ? null : string(item, "description");
            if (name.isEmpty() || trimSpace(name.charAt(0)) || trimSpace(name.charAt(name.length() - 1))
                    || !Normalizer.isNormalized(name, Normalizer.Form.NFC)
                    || name.codePoints().anyMatch(Character::isISOControl) || !validText(name, 80)
                    || !names.add(Normalizer.normalize(name.toLowerCase(Locale.ROOT).toUpperCase(Locale.ROOT),
                            Normalizer.Form.NFC))
                    || description != null && !validText(description, 500)) throw invalid();
            events.add(new Event(id, name, description));
        }
        return new Catalog(revision, events);
    }

    static JsonObject catalogJson(Catalog catalog) {
        JsonObject data = new JsonObject();
        data.addProperty("catalogRevision", catalog.revision());
        JsonArray rows = new JsonArray();
        for (Event event : catalog.events()) {
            JsonObject item = new JsonObject();
            item.addProperty("eventId", event.id());
            item.addProperty("name", event.name());
            if (event.description() == null) item.add("description", JsonNull.INSTANCE);
            else item.addProperty("description", event.description());
            rows.add(item);
        }
        data.add("events", rows);
        return data;
    }

    static void checkTuple(JsonObject json, PhoneBindingProtocol.Binding binding) {
        tuple(binding);
        if (number(json, "protocolVersion", 1) != 1
                || !binding.deviceId.equals(string(json, "deviceId"))
                || !binding.installationId.equals(string(json, "installationId"))
                || binding.bindingVersion != number(json, "bindingVersion", 1)) throw invalid();
    }

    static Code http(HomeyRestClient.Reply reply) {
        int status = reply.status;
        if (status == 401) return Code.AUTH_REQUIRED;
        if (status == 403) return Code.SCOPE_DENIED;
        if (status == 404) return Code.ROUTE_ERROR;
        if (status == 429) return Code.RATE_LIMITED;
        if (status >= 300 && status < 400) return Code.REDIRECT;
        if (reply.transportFailure != null) return reply.transportFailure;
        return status >= 200 && status < 300 ? Code.OK : Code.HTTP_ERROR;
    }

    private static Code errorCode(String code) {
        switch (code) {
            case "EVENT_NOT_AVAILABLE": return Code.EVENT_NOT_AVAILABLE;
            case "DISPATCH_UNAVAILABLE": return Code.DISPATCH_UNAVAILABLE;
            case "PARTIAL_DISPATCH": return Code.PARTIAL_DISPATCH;
            case "STALE_SAMPLE": case "PARTIAL_UPDATE": case "SCHEMA_NOT_READY":
                return Code.INVALID_RESPONSE;
            default: return HomeyRestClient.errorCode(code);
        }
    }

    private static Result failure(Code code, int status) {
        return new Result(code, status, null, false, 0);
    }

    /** Homey's JavaScript trim also removes Unicode separators and the byte order mark. */
    private static boolean trimSpace(char value) {
        return Character.isSpaceChar(value) || value == '\ufeff';
    }

    private static boolean validText(String value, int limit) {
        return value.codePointCount(0, value.length()) <= limit
                && value.codePoints().noneMatch(point -> point >= 0xd800 && point <= 0xdfff);
    }

    static void exact(JsonObject json, String... names) {
        if (json.size() != names.length) throw invalid();
        for (String name : names) if (!json.has(name)) throw invalid();
    }

    static String string(JsonObject json, String name) {
        JsonPrimitive value = json.getAsJsonPrimitive(name);
        if (value == null || !value.isString()) throw invalid();
        return value.getAsString();
    }

    static boolean bool(JsonObject json, String name) {
        JsonPrimitive value = json.getAsJsonPrimitive(name);
        if (value == null || !value.isBoolean()) throw invalid();
        return value.getAsBoolean();
    }

    static long number(JsonObject json, String name, long minimum) {
        JsonPrimitive value = json.getAsJsonPrimitive(name);
        if (value == null || !value.isNumber() || !value.getAsString().matches("0|[1-9][0-9]{0,15}")) throw invalid();
        long number = Long.parseLong(value.getAsString());
        if (number < minimum || number > MAX_INTEGER) throw invalid();
        return number;
    }

    /** Rejects duplicate keys at every level, trailing data and non-strict JSON. */
    static JsonObject object(String body) throws IOException {
        if (body == null || body.length() > CATALOG_BYTES) throw invalid();
        checkJsonTokens(body);
        try (JsonReader reader = new JsonReader(new StringReader(body))) {
            reader.setLenient(false);
            JsonObject object = read(reader, 0).getAsJsonObject();
            if (reader.peek() != com.google.gson.stream.JsonToken.END_DOCUMENT) throw invalid();
            return object;
        }
    }

    /** Applies RFC JSON string and literal rules before the legacy strict Gson reader. */
    private static void checkJsonTokens(String body) {
        for (int i = 0; i < body.length(); i++) {
            char current = body.charAt(i);
            if (current == '"') {
                i = stringEnd(body, i + 1);
            } else if (current == 't' || current == 'f' || current == 'n') {
                String literal = current == 't' ? "true" : current == 'f' ? "false" : "null";
                if (!body.startsWith(literal, i)) throw invalid();
                i += literal.length() - 1;
            } else if ("-+.eE0123456789{}[],: \t\r\n".indexOf(current) < 0) {
                throw invalid();
            }
        }
    }

    private static int stringEnd(String body, int start) {
        for (int i = start; i < body.length(); i++) {
            char current = body.charAt(i);
            if (current == '"') return i;
            if (current < 0x20) throw invalid();
            if (current != '\\') continue;
            if (++i >= body.length()) throw invalid();
            char escape = body.charAt(i);
            if (escape == 'u') {
                for (int digits = 0; digits < 4; digits++) {
                    if (++i >= body.length() || "0123456789abcdefABCDEF".indexOf(body.charAt(i)) < 0) throw invalid();
                }
            } else if ("\"\\/bfnrt".indexOf(escape) < 0) {
                throw invalid();
            }
        }
        throw invalid();
    }

    private static JsonElement read(JsonReader reader, int depth) throws IOException {
        if (depth > 8) throw invalid();
        switch (reader.peek()) {
            case BEGIN_OBJECT:
                JsonObject object = new JsonObject();
                reader.beginObject();
                while (reader.hasNext()) {
                    String name = reader.nextName();
                    if (object.has(name)) throw invalid();
                    object.add(name, read(reader, depth + 1));
                }
                reader.endObject();
                return object;
            case BEGIN_ARRAY:
                JsonArray array = new JsonArray();
                reader.beginArray();
                while (reader.hasNext()) array.add(read(reader, depth + 1));
                reader.endArray();
                return array;
            case STRING: return new JsonPrimitive(reader.nextString());
            case NUMBER: return JsonParser.parseString(reader.nextString());
            case BOOLEAN: return new JsonPrimitive(reader.nextBoolean());
            case NULL:
                reader.nextNull();
                return JsonNull.INSTANCE;
            default: throw invalid();
        }
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Invalid Events v1 envelope");
    }
}
