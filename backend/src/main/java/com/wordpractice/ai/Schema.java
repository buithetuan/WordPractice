package com.wordpractice.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Dựng schema kết quả cho Gemini (dạng OpenAPI rút gọn). */
public final class Schema {
  private static final JsonNodeFactory F = JsonNodeFactory.instance;

  private Schema() {}

  public static ObjectNode str(String description) {
    ObjectNode n = F.objectNode().put("type", "STRING");
    if (description != null) n.put("description", description);
    return n;
  }

  public static ObjectNode num(String description) {
    ObjectNode n = F.objectNode().put("type", "NUMBER");
    if (description != null) n.put("description", description);
    return n;
  }

  public static ObjectNode arr(JsonNode items, String description) {
    ObjectNode n = F.objectNode().put("type", "ARRAY");
    n.set("items", items);
    if (description != null) n.put("description", description);
    return n;
  }

  /** obj("a", schemaA, "b", schemaB, …): mọi trường đều bắt buộc. */
  public static ObjectNode obj(Object... kv) {
    ObjectNode n = F.objectNode().put("type", "OBJECT");
    ObjectNode props = n.putObject("properties");
    var req = n.putArray("required");
    var order = n.putArray("propertyOrdering");
    for (int i = 0; i < kv.length; i += 2) {
      String k = (String) kv[i];
      props.set(k, (JsonNode) kv[i + 1]);
      req.add(k);
      order.add(k);
    }
    return n;
  }
}
