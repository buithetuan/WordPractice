package com.wordpractice.common;

import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public record AppProperties(String materialsRoot, Owner owner, String studyZone, String dataDir) {

  public record Owner(String email, String password, String name) {}

  /** Thư mục lưu file người dùng tạo ra (ghi âm, ảnh đề Writing). */
  public java.nio.file.Path data() {
    return java.nio.file.Path.of(dataDir == null || dataDir.isBlank() ? "../data" : dataDir).toAbsolutePath().normalize();
  }

  public ZoneId zone() {
    return ZoneId.of(studyZone == null || studyZone.isBlank() ? "Asia/Ho_Chi_Minh" : studyZone);
  }
}
