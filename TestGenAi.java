import com.google.genai.Client;
public class TestGenAi {
    public static void main(String[] args) throws Exception {
        Client client = Client.builder().apiKey("AIzaSyCnIj2kf31-ZxtiDY8kAIuR90bA4_uPLfk").build();
        System.out.println(client.models().generateContent("gemini-1.5-flash", "hi", null).text());
    }
}
