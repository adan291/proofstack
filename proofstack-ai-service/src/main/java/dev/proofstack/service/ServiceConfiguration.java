package dev.proofstack.service;

import dev.proofstack.adapter.in.rest.ApiExceptionHandler;
import dev.proofstack.adapter.in.rest.AskController;
import dev.proofstack.adapter.in.rest.RateLimitFilter;
import dev.proofstack.adapter.yaml.YamlProfileSource;
import dev.proofstack.adapter.out.llm.AiSettings;
import dev.proofstack.adapter.out.llm.AiSettingsStore;
import dev.proofstack.adapter.out.llm.LlmAssistants;
import dev.proofstack.adapter.out.springai.ChatModelAnswerGenerator;
import dev.proofstack.adapter.out.springai.SettingsAnswerGenerator;
import dev.proofstack.adapter.out.springai.VectorStoreKnowledgeIndex;
import dev.proofstack.core.application.AskService;
import dev.proofstack.core.domain.Profile;
import dev.proofstack.core.port.out.AnswerGenerator;
import tools.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.time.Clock;
import java.util.Objects;

/** Composition root: the only place that knows both the core and the concrete adapters. */
@Configuration(proxyBeanMethods = false)
class ServiceConfiguration {

    private static final Logger log = LoggerFactory.getLogger(ServiceConfiguration.class);

    @Bean
    Profile profile(ProofstackProperties props) {
        Objects.requireNonNull(props.profile(), "proofstack.profile (PROOFSTACK_PROFILE) must point to a profile.yaml");
        // An invalid profile throws here and the service refuses to start (R3.7).
        return new YamlProfileSource().loadForIndex(props.profile());
    }

    @Bean
    VectorStoreKnowledgeIndex knowledgeIndex(EmbeddingModel embeddingModel, ProofstackProperties props) {
        return new VectorStoreKnowledgeIndex(SimpleVectorStore.builder(embeddingModel).build(),
                props.rag().documentPrefix(), props.rag().queryPrefix());
    }

    /**
     * Answers with the Spring AI chat model (Ollama) by default. With {@code proofstack.chat.source=settings}
     * (PROOFSTACK_CHAT_SOURCE) it uses the shared AI settings instead (PROOFSTACK_AI_* variables or
     * ~/.proofstack/ai.json), so any provider works without changing the build. Opt-in on purpose: the questions
     * leave the machine only when the operator asks for it. Embeddings stay on Ollama either way.
     */
    @Bean
    AnswerGenerator answerGenerator(ChatModel chatModel, @Value("${proofstack.chat.source:spring-ai}") String source) {
        if (!"settings".equalsIgnoreCase(source.strip())) {
            return new ChatModelAnswerGenerator(chatModel);
        }
        AiSettings settings = configuredSettings(source);
        log.info("Answering with {}", settings);
        ObjectMapper json = new ObjectMapper();
        return new SettingsAnswerGenerator(LlmAssistants.client(settings, json), json);
    }

    private static AiSettings configuredSettings(String source) {
        var env = System.getenv();
        return new AiSettingsStore(AiSettingsStore.file(env), env).resolve().orElseThrow(() -> new IllegalStateException(
                "proofstack.chat.source=" + source + " but no AI settings were found. Set PROOFSTACK_AI_PROTOCOL, "
                        + "PROOFSTACK_AI_BASE_URL and PROOFSTACK_AI_MODEL (and PROOFSTACK_AI_API_KEY if needed)."));
    }

    @Bean
    AskService askService(Profile profile, VectorStoreKnowledgeIndex index, AnswerGenerator generator,
                          ProofstackProperties props) {
        return new AskService(profile, index, generator,
                new AskService.RetrievalPolicy(props.rag().topK(), props.rag().minScore()));
    }

    @Bean
    ApplicationRunner indexOnStartup(AskService askService, ProofstackProperties props) {
        return args -> {
            if (props.indexOnStartup()) {
                log.info("Indexed {} knowledge chunks", askService.index());
            }
        };
    }

    @Bean
    AskController askController(AskService askService, VectorStoreKnowledgeIndex index, MeterRegistry registry,
                                @Value("${spring.ai.ollama.chat.model:unknown}") String ollamaModel,
                                @Value("${proofstack.chat.source:spring-ai}") String source) {
        String model = "settings".equalsIgnoreCase(source.strip()) ? configuredSettings(source).model() : ollamaModel;
        return new AskController(new ObservedAskPortfolio(askService, registry),
                new AskController.ServiceInfo(index::size, model));
    }

    @Bean
    ApiExceptionHandler apiExceptionHandler() {
        return new ApiExceptionHandler();
    }

    @Bean
    FilterRegistrationBean<RateLimitFilter> rateLimitFilter(ProofstackProperties props, Counter rateLimitedCounter) {
        FilterRegistrationBean<RateLimitFilter> registration = new FilterRegistrationBean<>(
                new RateLimitFilter(new RateLimitFilter.Limits(props.requestsPerMinute(),
                        props.globalRequestsPerMinute(), props.maxConcurrentQuestions()),
                        Clock.systemUTC(), rateLimitedCounter::increment));
        registration.addUrlPatterns("/api/ask");
        return registration;
    }

    @Bean
    WebMvcConfigurer cors(ProofstackProperties props) {
        return new WebMvcConfigurer() {
            @Override
            public void addCorsMappings(CorsRegistry registry) {
                if (props.cors().allowedOrigins().isEmpty()) {
                    return; // same-origin only
                }
                registry.addMapping("/api/**")
                        .allowedOrigins(props.cors().allowedOrigins().toArray(String[]::new))
                        .allowedMethods("GET", "POST")
                        .allowedHeaders("Content-Type")
                        .allowCredentials(false)
                        .maxAge(3600);
            }
        };
    }
}
