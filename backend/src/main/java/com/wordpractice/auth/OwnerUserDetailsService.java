package com.wordpractice.auth;

import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class OwnerUserDetailsService implements UserDetailsService {
  private final JdbcClient db;

  public OwnerUserDetailsService(JdbcClient db) {
    this.db = db;
  }

  @Override
  public UserDetails loadUserByUsername(String email) {
    return db.sql("select email, password_hash from app_user where lower(email) = lower(:e)")
        .param("e", email == null ? "" : email.trim())
        .query((rs, i) -> User.withUsername(rs.getString(1))
            .password(rs.getString(2))
            .authorities(List.of(new SimpleGrantedAuthority("ROLE_OWNER")))
            .build())
        .optional()
        .orElseThrow(() -> new UsernameNotFoundException("not found"));
  }

  public String displayName(String email) {
    return db.sql("select display_name from app_user where lower(email) = lower(:e)")
        .param("e", email).query(String.class).optional().orElse(email);
  }
}
