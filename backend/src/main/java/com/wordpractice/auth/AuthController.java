package com.wordpractice.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.NotBlank;
import java.security.Principal;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class AuthController {
  private final AuthenticationManager authManager;
  private final SecurityContextRepository contextRepo;
  private final RememberMeSupport rememberMe;
  private final OwnerUserDetailsService users;

  public AuthController(AuthenticationManager authManager, SecurityContextRepository contextRepo,
                        RememberMeSupport rememberMe, OwnerUserDetailsService users) {
    this.authManager = authManager;
    this.contextRepo = contextRepo;
    this.rememberMe = rememberMe;
    this.users = users;
  }

  public record LoginRequest(@NotBlank String email, @NotBlank String password) {}

  @GetMapping("/health")
  Map<String, String> health() {
    return Map.of("status", "ok");
  }

  @PostMapping("/auth/login")
  ResponseEntity<?> login(@Validated @RequestBody LoginRequest body,
                          HttpServletRequest req, HttpServletResponse res) {
    Authentication auth;
    try {
      auth = authManager.authenticate(
          UsernamePasswordAuthenticationToken.unauthenticated(body.email().trim(), body.password()));
    } catch (AuthenticationException e) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
          .body(Map.of("message", "Email hoặc mật khẩu không đúng"));
    }
    SecurityContext context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(auth);
    SecurityContextHolder.setContext(context);
    contextRepo.saveContext(context, req, res);
    rememberMe.services().loginSuccess(req, res, auth);
    return ResponseEntity.ok(me(auth.getName()));
  }

  @GetMapping("/auth/me")
  Map<String, String> me(Principal principal) {
    return me(principal.getName());
  }

  private Map<String, String> me(String email) {
    return Map.of("email", email, "displayName", users.displayName(email));
  }
}
