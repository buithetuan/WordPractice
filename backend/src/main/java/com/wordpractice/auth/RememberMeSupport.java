package com.wordpractice.auth;

import com.wordpractice.common.Text;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.web.authentication.rememberme.TokenBasedRememberMeServices;
import org.springframework.stereotype.Component;

/**
 * Cookie ghi nhớ đăng nhập 30 ngày, để khởi động lại backend không phải đăng nhập lại.
 * Khoá ký cookie suy ra từ mật khẩu đã băm: đổi mật khẩu thì mọi cookie cũ mất hiệu lực.
 */
@Component
public class RememberMeSupport {
  private static final int THIRTY_DAYS = 30 * 24 * 3600;
  private final TokenBasedRememberMeServices services;

  public RememberMeSupport(OwnerUserDetailsService users, JdbcClient db, OwnerAccount ownerReady) {
    String seed = db.sql("select coalesce(string_agg(password_hash, ''), 'wordpractice') from app_user")
        .query(String.class).optional().orElse("wordpractice");
    services = new TokenBasedRememberMeServices(Text.sha256("wp-remember:" + seed), users);
    services.setAlwaysRemember(true);
    services.setTokenValiditySeconds(THIRTY_DAYS);
    services.setCookieName("wp_remember");
  }

  public TokenBasedRememberMeServices services() {
    return services;
  }
}
