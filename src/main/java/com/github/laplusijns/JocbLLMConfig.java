package com.github.laplusijns;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import com.openai.client.OpenAIClient;
import com.openai.client.OpenAIClientAsync;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.setup.OpenAiSetup;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@ConditionalOnProperty(
        prefix = "spring.ai.openai",
        name = {"base-url"})
@Configuration
public class JocbLLMConfig {

    /** 呼叫 LLM 的逾時時間與重試次數改由設定檔／設定頁面提供（見 JocbProperties.Ocr）。 */
    private final JocbProperties jocbProperties;

    @Value("${spring.ai.openai.base-url}")
    String baseUrl;

    @Value("${spring.ai.openai.api-key:}")
    String apiKey;

    @Value("${spring.ai.openai.chat.options.model}")
    String optionsModel;

    public JocbLLMConfig(final JocbProperties jocbProperties) {
        this.jocbProperties = jocbProperties;
    }

    @Bean
    ChatModel chatModel() {
        // Spring AI 2.1 起底層改用官方 openai-java SDK，原本的 OpenAiApi 已經移除。
        // 這裡改用官方的 OpenAiSetup 建立 client：它會處理 HttpClient、逾時、重試，
        // 並且在 api-key 為空字串時自動進入「無認證模式」（不送出 Authorization 標頭），
        // 因此仍可連線到不驗證的相容端點（例如本地 Ollama）。
        //
        // 注意：OpenAiChatModel.Builder#build() 會同時需要同步與非同步兩個 client。
        // 只提供其中一個時，另一個會改用 options 內的 baseUrl/apiKey 自行建立而失敗，
        // 因此這裡兩個都必須明確給定。
        final var openAiChatOptions =
                OpenAiChatOptions.builder().model(optionsModel).temperature(0.0).build();
        return OpenAiChatModel.builder()
                .options(openAiChatOptions)
                .openAiClient(syncClient())
                .openAiClientAsync(asyncClient())
                .build();
    }

    private OpenAIClient syncClient() {
        return OpenAiSetup.setupSyncClient(
                baseUrl,
                apiKey,
                null,
                null,
                null,
                null,
                false,
                false,
                optionsModel,
                timeout(),
                jocbProperties.getOcr().getMaxRetries(),
                null,
                null,
                ObservationRegistry.NOOP,
                null,
                List.of());
    }

    private OpenAIClientAsync asyncClient() {
        return OpenAiSetup.setupAsyncClient(
                baseUrl,
                apiKey,
                null,
                null,
                null,
                null,
                false,
                false,
                optionsModel,
                timeout(),
                jocbProperties.getOcr().getMaxRetries(),
                null,
                null,
                ObservationRegistry.NOOP,
                null,
                List.of());
    }

    private Duration timeout() {
        return Duration.ofSeconds(jocbProperties.getOcr().getTimeoutSeconds());
    }

    @Bean(destroyMethod = "close", name = "ocrExecutor")
    ExecutorService ocrExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }
}
