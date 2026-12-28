package pt.googol.googol_web.dto;

import java.util.List;

public class ChatRequestDTO {
    private String model;
    private List<ChatMessageDTO> messages;
    private Double temperature;

    public String getModel() { return model; }
    public void setModel(String model) { this.model = model; }

    public List<ChatMessageDTO> getMessages() { return messages; }
    public void setMessages(List<ChatMessageDTO> messages) { this.messages = messages; }

    public Double getTemperature() { return temperature; }
    public void setTemperature(Double temperature) { this.temperature = temperature; }
}
