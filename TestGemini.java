import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import com.google.genai.Client;

public class TestGemini {
    public static void main(String[] args) throws Exception {
        String apiKey = System.getenv("GOOGLE_API_KEY");
        if (apiKey == null) { System.out.println("No key"); return; }
        
        Client client = Client.builder().apiKey(apiKey).build();
        GoogleGenAiChatModel model = GoogleGenAiChatModel.builder().genAiClient(client).build();
        
        var response = model.call(new Prompt("hi", GoogleGenAiChatOptions.builder().model("gemini-2.5-pro").build()));
        System.out.println("TEXT: [" + response.getResult().getOutput().getText() + "]");
    }
}
