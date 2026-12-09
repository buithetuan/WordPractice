package com.wordpractice;

import java.util.TimeZone;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class WordPracticeApplication {
  public static void main(String[] args) {
    // Windows báo múi giờ "Asia/Saigon", PostgreSQL mới không nhận tên này lúc kết nối.
    // Lưu mọi thời điểm theo UTC; ngày học tính theo Asia/Ho_Chi_Minh trong StudyClock.
    TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
    SpringApplication.run(WordPracticeApplication.class, args);
  }
}
