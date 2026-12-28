package pt.googol.googol_web;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@SpringBootApplication
public class GoogolWebApplication {

	public static void main(String[] args) {
		SpringApplication.run(GoogolWebApplication.class, args);
	}

}
