package com.wordpractice.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wordpractice.common.ApiException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Gọi Gemini (generateContent) và nhận JSON theo schema. Mọi lần gọi ghi vào ai_call kèm số token;
 * khoá API chỉ gửi trong header, không ghi log, không lưu DB.
 */
@Component
public class GeminiClient {
  private static final Logger log = LoggerFactory.getLogger(GeminiClient.class);

  /** Phần nội dung gửi kèm: chữ hoặc ảnh. */
  public sealed interface Part permits Text, Image {}

  public record Text(String text) implements Part {}

  public record Image(String mime, byte[] data) implements Part {}

  public record Result(JsonNode data, long aiCallId) {}

  private final String apiKey;
  private final String model;
  private final ObjectMapper mapper;
  private final JdbcClient db;
  private final RestClient http;

  public GeminiClient(@Value("${GEMINI_API_KEY:}") String apiKey,
                      @Value("${GEMINI_MODEL:gemini-3-flash-preview}") String model,
                      ObjectMapper mapper, JdbcClient db) {
    this.apiKey = apiKey == null ? "" : apiKey.trim();
    this.model = model;
    this.mapper = mapper;
    this.db = db;
    var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build());
    factory.setReadTimeout(Duration.ofSeconds(150));
    this.http = RestClient.builder().baseUrl("https://generativelanguage.googleapis.com/v1beta")
        .requestFactory(factory).build();
  }

  public boolean configured() {
    return !apiKey.isEmpty();
  }

  public String model() {
    return model;
  }

  /**
   * @param tool   giá trị cột ai_call.tool
   * @param schema schema JSON của kết quả (kiểu OpenAPI mà Gemini nhận)
   */
  public Result json(String tool, String system, List<Part> parts, JsonNode schema, double temperature) {
    if (!configured()) {
      throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
          "Chưa có khoá Gemini. Thêm GEMINI_API_KEY vào file .env rồi khởi động lại backend.");
    }
    ObjectNode body = mapper.createObjectNode();
    body.putObject("systemInstruction").putArray("parts").addObject().put("text", system);
    ArrayNode ps = body.putArray("contents").addObject().put("role", "user").putArray("parts");
    ObjectNode logged = body.deepCopy();
    ArrayNode loggedParts = (ArrayNode) logged.get("contents").get(0).get("parts");
    for (Part p : parts) {
      if (p instanceof Text t) {
        ps.addObject().put("text", t.text());
        loggedParts.addObject().put("text", t.text());
      } else if (p instanceof Image img) {
        ps.addObject().putObject("inlineData").put("mimeType", img.mime())
            .put("data", Base64.getEncoder().encodeToString(img.data()));
        loggedParts.addObject().put("image", img.mime() + ", " + img.data().length + " byte");
      }
    }
    ObjectNode gen = body.putObject("generationConfig");
    gen.put("responseMimeType", "application/json");
    gen.set("responseSchema", schema);
    gen.put("temperature", temperature);
    logged.set("generationConfig", gen.deepCopy());

    long started = System.nanoTime();
    JsonNode resp = null;
    String status = "OK";
    String error = null;
    JsonNode data = null;
    try {
      resp = http.post().uri("/models/{m}:generateContent", model)
          .header("x-goog-api-key", apiKey)
          .contentType(MediaType.APPLICATION_JSON)
          .body(mapper.writeValueAsString(body))
          .retrieve().body(JsonNode.class);
      StringBuilder text = new StringBuilder();
      JsonNode cand = resp == null ? null : resp.path("candidates").path(0);
      for (JsonNode part : cand == null ? mapper.createArrayNode() : cand.path("content").path("parts")) {
        if (part.path("thought").asBoolean(false)) continue;
        text.append(part.path("text").asText(""));
      }
      if (text.isEmpty()) {
        status = "INVALID_OUTPUT";
        error = "Gemini không trả nội dung (" + (cand == null ? "?" : cand.path("finishReason").asText("?")) + ")";
      } else {
        try {
          data = mapper.readTree(text.toString());
        } catch (Exception e) {
          status = "INVALID_OUTPUT";
          error = "Kết quả không phải JSON hợp lệ";
        }
      }
    } catch (RestClientResponseException e) {
      status = "ERROR";
      error = "HTTP " + e.getStatusCode().value() + ": " + shorten(e.getResponseBodyAsString());
    } catch (Exception e) {
      status = "ERROR";
      error = e.getClass().getSimpleName() + ": " + shorten(String.valueOf(e.getMessage()));
    }
    int latency = (int) ((System.nanoTime() - started) / 1_000_000);
    JsonNode usage = resp == null ? null : resp.path("usageMetadata");
    Integer in = usage == null || usage.path("promptTokenCount").isMissingNode() ? null : usage.path("promptTokenCount").asInt();
    Integer out = usage == null || usage.path("candidatesTokenCount").isMissingNode() ? null
        : usage.path("candidatesTokenCount").asInt() + usage.path("thoughtsTokenCount").asInt(0);
    long callId;
    try {
      callId = db.sql("""
          insert into ai_call (tool, model, request, response, status, error, input_tokens, output_tokens, latency_ms)
          values (:t, :m, cast(:req as jsonb), cast(:res as jsonb), :s, :e, :i, :o, :l) returning id
          """).param("t", tool).param("m", model).param("req", mapper.writeValueAsString(logged))
          .param("res", data == null ? null : mapper.writeValueAsString(data))
          .param("s", status).param("e", error).param("i", in).param("o", out).param("l", latency)
          .query(Long.class).single();
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
    if (data == null) {
      log.warn("Gemini {} lỗi: {}", tool, error);
      throw new ApiException(HttpStatus.BAD_GATEWAY, "AI chưa trả kết quả dùng được: " + error);
    }
    return new Result(data, callId);
  }

  private static String shorten(String s) {
    if (s == null) return "";
    String t = s.replaceAll("\\s+", " ");
    return t.length() > 300 ? t.substring(0, 300) + "…" : t;
  }
}
