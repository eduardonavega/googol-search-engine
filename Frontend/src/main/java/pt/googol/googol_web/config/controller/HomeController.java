package pt.googol.googol_web.controller;

import java.util.regex.Pattern;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import pt.googol.googol_web.rmi.RmiGatewayClient;

@Controller
public class HomeController {

    private final RmiGatewayClient gatewayClient;

    public HomeController(RmiGatewayClient gatewayClient) {
        this.gatewayClient = gatewayClient;
    }

    @GetMapping("/")
    public String home() {
        return "home";
    }

    @PostMapping("/index")
    public String indexUrl(@RequestParam("url") String url, Model model) {
        String message;
        if (!isValidURL(url)) {
            message = "URL inválido.";
        } else {
            try {
                message = gatewayClient.indexURL(url);
            } catch (Exception e) {
                message = "Erro ao indexar URL: " + e.getMessage();
            }
        }
        model.addAttribute("message", message);
        return "home";
    }

    private boolean isValidURL(String url) {
        String regex = "^(https?|ftp)://[^\\s/$.?#].\\S*$";
        return Pattern.compile(regex).matcher(url).matches();
    }
}
