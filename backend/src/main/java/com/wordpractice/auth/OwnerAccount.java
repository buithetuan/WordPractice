package com.wordpractice.auth;

import com.wordpractice.common.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Tạo hoặc cập nhật tài khoản chủ dự án từ OWNER_EMAIL / OWNER_PASSWORD trong .env lúc khởi động.
 * Đổi mật khẩu trong .env rồi khởi động lại là xong. Không có màn đăng ký.
 */
@Component
public class OwnerAccount {
  private static final Logger log = LoggerFactory.getLogger(OwnerAccount.class);

  public OwnerAccount(AppProperties props, JdbcClient db, PasswordEncoder encoder) {
    AppProperties.Owner owner = props.owner();
    String email = owner == null ? null : owner.email();
    String password = owner == null ? null : owner.password();
    if (email == null || email.isBlank() || password == null || password.isBlank()) {
      log.warn("Chưa có OWNER_EMAIL / OWNER_PASSWORD trong .env: chưa thể đăng nhập.");
      return;
    }
    String name = owner.name() == null || owner.name().isBlank() ? "Chủ dự án" : owner.name();
    var current = db.sql("select password_hash from app_user where lower(email) = lower(:e)")
        .param("e", email.trim()).query(String.class).optional();
    if (current.isEmpty()) {
      db.sql("insert into app_user (email, password_hash, display_name) values (:e, :h, :n)")
          .param("e", email.trim()).param("h", encoder.encode(password)).param("n", name).update();
      log.info("Đã tạo tài khoản chủ dự án.");
    } else if (!encoder.matches(password, current.get())) {
      db.sql("update app_user set password_hash = :h, display_name = :n where lower(email) = lower(:e)")
          .param("e", email.trim()).param("h", encoder.encode(password)).param("n", name).update();
      log.info("Đã cập nhật mật khẩu tài khoản chủ dự án theo .env.");
    } else {
      db.sql("update app_user set display_name = :n where lower(email) = lower(:e)")
          .param("e", email.trim()).param("n", name).update();
    }
  }
}
