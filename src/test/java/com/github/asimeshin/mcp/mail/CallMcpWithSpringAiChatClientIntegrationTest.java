package com.github.asimeshin.mcp.mail;

import static com.github.asimeshin.mcp.mail.CallMcpWithSpringAiChatClientIntegrationTest.SpringAiForTestConfiguration;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.icegreen.greenmail.configuration.GreenMailConfiguration;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetupTest;
import io.modelcontextprotocol.client.McpAsyncClient;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import jakarta.mail.Message;
import jakarta.mail.internet.MimeMessage;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.mcp.client.autoconfigure.McpClientAutoConfiguration;
import org.springframework.ai.mcp.client.autoconfigure.NamedClientMcpTransport;
import org.springframework.ai.mcp.client.autoconfigure.configurer.McpAsyncClientConfigurer;
import org.springframework.ai.mcp.client.autoconfigure.configurer.McpSyncClientConfigurer;
import org.springframework.ai.mcp.client.autoconfigure.properties.McpClientCommonProperties;
import org.springframework.ai.mcp.customizer.McpAsyncClientCustomizer;
import org.springframework.ai.mcp.customizer.McpSyncClientCustomizer;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.util.CollectionUtils;

@Slf4j
@Execution(ExecutionMode.SAME_THREAD)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@EnableAutoConfiguration
@SpringBootTest(
        classes = {MailMcpApplication.class, SpringAiForTestConfiguration.class, McpClientAutoConfiguration.class},
        webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT)
@EnabledIfEnvironmentVariable(named = "SPRING_AI_GIGACHAT_CLIENT_ID", matches = ".+")
@EnabledIfEnvironmentVariable(named = "SPRING_AI_GIGACHAT_CLIENT_SECRET", matches = ".+")
public class CallMcpWithSpringAiChatClientIntegrationTest {

    @RegisterExtension
    static GreenMailExtension greenMail = new GreenMailExtension(ServerSetupTest.SMTP)
            .withConfiguration(GreenMailConfiguration.aConfig().withUser("sender@test.com", "test"));

    @Lazy
    @Configuration
    public static class SpringAiForTestConfiguration {

        @Bean
        public ChatClient chatClient(
                final ChatClient.Builder builder, final ToolCallbackProvider toolCallbackProvider) {
            return builder.clone()
                    .defaultSystem("Ты полезный асистент")
                    .defaultToolCallbacks(toolCallbackProvider)
                    .build();
        }
    }

    @Lazy
    @Configuration
    @EnableConfigurationProperties({McpClientCommonProperties.class})
    public static class McpClientAutoConfiguration {

        private String connectedClientName(String clientName, String serverConnectionName) {
            return clientName + " - " + serverConnectionName;
        }

        @Bean
        @ConditionalOnProperty(
                prefix = "spring.ai.mcp.client",
                name = {"type"},
                havingValue = "SYNC",
                matchIfMissing = true)
        public List<McpSyncClient> mcpSyncClients(
                McpSyncClientConfigurer mcpSyncClientConfigurer,
                McpClientCommonProperties commonProperties,
                ObjectProvider<List<NamedClientMcpTransport>> transportsProvider) {
            List<McpSyncClient> mcpSyncClients = new ArrayList();
            List<NamedClientMcpTransport> namedTransports =
                    transportsProvider.stream().flatMap(Collection::stream).toList();
            if (!CollectionUtils.isEmpty(namedTransports)) {
                for (NamedClientMcpTransport namedTransport : namedTransports) {
                    McpSchema.Implementation clientInfo = new McpSchema.Implementation(
                            this.connectedClientName(commonProperties.getName(), namedTransport.name()),
                            commonProperties.getVersion());
                    McpClient.SyncSpec spec = McpClient.sync(namedTransport.transport())
                            .clientInfo(clientInfo)
                            .requestTimeout(commonProperties.getRequestTimeout());
                    spec = mcpSyncClientConfigurer.configure(namedTransport.name(), spec);
                    McpSyncClient client = spec.build();
                    if (commonProperties.isInitialized()) {
                        client.initialize();
                    }

                    mcpSyncClients.add(client);
                }
            }

            return mcpSyncClients;
        }

        @Bean
        @ConditionalOnProperty(
                prefix = "spring.ai.mcp.client",
                name = {"type"},
                havingValue = "SYNC",
                matchIfMissing = true)
        public org.springframework.ai.mcp.client.autoconfigure.McpClientAutoConfiguration.CloseableMcpSyncClients
                makeSyncClientsClosable(List<McpSyncClient> clients) {
            return new org.springframework.ai.mcp.client.autoconfigure.McpClientAutoConfiguration
                    .CloseableMcpSyncClients(clients);
        }

        @Bean
        @ConditionalOnMissingBean
        @ConditionalOnProperty(
                prefix = "spring.ai.mcp.client",
                name = {"type"},
                havingValue = "SYNC",
                matchIfMissing = true)
        McpSyncClientConfigurer mcpSyncClientConfigurer(ObjectProvider<McpSyncClientCustomizer> customizerProvider) {
            return new McpSyncClientConfigurer(
                    customizerProvider.orderedStream().toList());
        }

        @Bean
        @ConditionalOnProperty(
                prefix = "spring.ai.mcp.client",
                name = {"type"},
                havingValue = "ASYNC")
        public List<McpAsyncClient> mcpAsyncClients(
                McpAsyncClientConfigurer mcpAsyncClientConfigurer,
                McpClientCommonProperties commonProperties,
                ObjectProvider<List<NamedClientMcpTransport>> transportsProvider) {
            List<McpAsyncClient> mcpAsyncClients = new ArrayList();
            List<NamedClientMcpTransport> namedTransports =
                    transportsProvider.stream().flatMap(Collection::stream).toList();
            if (!CollectionUtils.isEmpty(namedTransports)) {
                for (NamedClientMcpTransport namedTransport : namedTransports) {
                    McpSchema.Implementation clientInfo = new McpSchema.Implementation(
                            this.connectedClientName(commonProperties.getName(), namedTransport.name()),
                            commonProperties.getVersion());
                    McpClient.AsyncSpec spec = McpClient.async(namedTransport.transport())
                            .clientInfo(clientInfo)
                            .requestTimeout(commonProperties.getRequestTimeout());
                    spec = mcpAsyncClientConfigurer.configure(namedTransport.name(), spec);
                    McpAsyncClient client = spec.build();
                    if (commonProperties.isInitialized()) {
                        client.initialize().block();
                    }

                    mcpAsyncClients.add(client);
                }
            }

            return mcpAsyncClients;
        }

        @Bean
        @ConditionalOnProperty(
                prefix = "spring.ai.mcp.client",
                name = {"type"},
                havingValue = "ASYNC")
        public org.springframework.ai.mcp.client.autoconfigure.McpClientAutoConfiguration.CloseableMcpAsyncClients
                makeAsyncClientsClosable(List<McpAsyncClient> clients) {
            return new org.springframework.ai.mcp.client.autoconfigure.McpClientAutoConfiguration
                    .CloseableMcpAsyncClients(clients);
        }

        @Bean
        @ConditionalOnMissingBean
        @ConditionalOnProperty(
                prefix = "spring.ai.mcp.client",
                name = {"type"},
                havingValue = "ASYNC")
        McpAsyncClientConfigurer mcpAsyncClientConfigurer(ObjectProvider<McpAsyncClientCustomizer> customizerProvider) {
            return new McpAsyncClientConfigurer(
                    customizerProvider.orderedStream().toList());
        }
    }

    @Autowired
    private ChatClient chatClient;

    @AfterEach
    public void reset() {
        greenMail.reset();
    }

    @Test
    @Order(1)
    @SneakyThrows
    void testWithCc() {
        final ChatClient.CallResponseSpec call = chatClient
                .prompt()
                .user(
                        """
                        Отправь email письмо:
                            от адреса sender@test.com
                            на адреса recipient@test.com, recipient2@test.com
                            в копию поставь адрес cc@test.com
                            тема письма: "Изменения в пакете услуг"
                            содержание письма: "Дорогой пользователь, теперь вы платите миллион в месяц!"
                        """)
                .call();
        log.info(call.content());

        assertTrue(greenMail.waitForIncomingEmail(5000, 3));
        printMessages(3);

        final Message messageTo = greenMail.getReceivedMessages()[0];
        assertEquals("Изменения в пакете услуг", messageTo.getSubject());
        assertEquals("sender@test.com", messageTo.getFrom()[0].toString());
        assertEquals("recipient@test.com", messageTo.getAllRecipients()[0].toString());
        assertEquals("cc@test.com", messageTo.getRecipients(Message.RecipientType.CC)[0].toString());
        assertEquals(
                "Дорогой пользователь, теперь вы платите миллион в месяц!",
                messageTo.getContent().toString());
    }

    @Test
    @Order(2)
    @SneakyThrows
    void testWithoutCc() {
        final ChatClient.CallResponseSpec call2 = chatClient
                .prompt()
                .user(
                        """
                        Отправь email письмо:
                            от адреса sender@test.com
                            на адреса testing2@test.com, testing23@test.com
                            тема письма: "Изменения в пакете услуг"
                            содержание письма: "Дорогой пользователь, теперь вы платите два миллиона в месяц!"
                        """)
                .call();
        log.info(call2.content());

        assertTrue(greenMail.waitForIncomingEmail(5000, 2));
        printMessages(2);

        final MimeMessage withoutCc = greenMail.getReceivedMessages()[0];
        assertEquals("Изменения в пакете услуг", withoutCc.getSubject());
        assertEquals("sender@test.com", withoutCc.getFrom()[0].toString());
        assertEquals("testing2@test.com", withoutCc.toString());
        assertNull(withoutCc.getRecipients(Message.RecipientType.CC));
        assertEquals(
                "Дорогой пользователь, теперь вы платите два миллиона в месяц!",
                withoutCc.getContent().toString());
    }

    @SneakyThrows
    void printMessages(final int count) {
        for (int i = 0; i < count; i++) {
            final MimeMessage receivedMessage = greenMail.getReceivedMessages()[i];
            log.info(
                    "Received email {}: \n\tFrom={} \n\tTo={} \n\tCc={} \n\tContent={}",
                    i,
                    receivedMessage.getFrom(),
                    receivedMessage.getRecipients(Message.RecipientType.TO),
                    receivedMessage.getRecipients(Message.RecipientType.CC),
                    receivedMessage.getContent());
        }
    }
}
