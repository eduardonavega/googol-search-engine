package pt.googol.googol_web.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import pt.googol.googol_web.rmi.RmiGatewayClient;

@Controller
public class StatsController {

    private final RmiGatewayClient gatewayClient;

    public StatsController(RmiGatewayClient gatewayClient) {
        this.gatewayClient = gatewayClient;
    }

    @GetMapping("/stats")
    public String stats(Model model) {
        try {
            String stats = gatewayClient.getSystemStats();
            model.addAttribute("stats", stats);
        } catch (Exception e) {
            model.addAttribute("error", "Erro ao obter estatísticas: " + e.getMessage());
        }
        return "stats";
    }
}
