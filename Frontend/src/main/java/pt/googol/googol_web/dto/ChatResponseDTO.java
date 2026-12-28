package pt.googol.googol_web.dto;

import java.util.List;

public class ChatResponseDTO {
    private List<ChatChoiceDTO> choices;

    public List<ChatChoiceDTO> getChoices() { return choices; }
    public void setChoices(List<ChatChoiceDTO> choices) { this.choices = choices; }

    public static class ChatChoiceDTO {
        private ChatMessageDTO message;

        public ChatMessageDTO getMessage() { return message; }
        public void setMessage(ChatMessageDTO message) { this.message = message; }
    }
}
