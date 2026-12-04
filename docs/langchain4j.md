# Building AI Applications with CoilBase and LangChain4j

CoilBase does not ship an AI stack or a Spring AI equivalent. Call [LangChain4j](https://docs.langchain4j.dev/) from an
ordinary service, with the same constructor wiring used for repositories. This guide uses LangChain4j **1.24.1**
(`dev.langchain4j:langchain4j`). Leave out the Spring Boot starters in
[langchain4j-spring](https://github.com/langchain4j/langchain4j-spring).

**Checked here** means a local test drove `AiServices` with a hand-written `ChatModel` and no network call.
**Documented by LangChain4j** means the project documents the capability and this recipe did not run it.

## Setup

Add the library next to `coilbase-core` or `coilbase-jex`. Leave out `langchain4j-open-ai` and other provider modules
until the application has a real model.

```xml
<dependency>
  <groupId>dev.langchain4j</groupId>
  <artifactId>langchain4j</artifactId>
  <version>1.24.1</version>
</dependency>
```

Pass the model in from `main` or a test. For a hosted model, construct `OpenAiChatModel` as described in
[Get started](https://docs.langchain4j.dev/get-started) and pass that instance to the same constructor.

```java
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.UserMessage;

public final class SupportReplyService {
    private final Assistant assistant;

    public SupportReplyService(ChatModel model, Arithmetic arithmetic) {
        this.assistant = AiServices.builder(Assistant.class)
                .chatModel(model)
                .tools(arithmetic)
                .build();
    }

    public String reply(String question) {
        return assistant.reply(question);
    }

    public Summary summarize(String notes) {
        return assistant.summarize(notes);
    }

    public String calculate(String request) {
        return assistant.calculate(request);
    }

    public interface Assistant {
        String reply(String question);

        @UserMessage("Summarize these notes as JSON with title and itemCount: {{it}}")
        Summary summarize(String notes);

        String calculate(String request);
    }

    public record Summary(String title, int itemCount) {}

    public static final class Arithmetic {
        @Tool("Add two integers")
        public int add(@P(name = "a") int a, @P(name = "b") int b) {
            return a + b;
        }
    }
}
```

`@P(name = "...")` keeps tool argument names stable when the compiler runs without `-parameters`. See
[Tools](https://docs.langchain4j.dev/tutorials/tools). The record example parses JSON returned by the model. It does
not turn on a provider's JSON Schema mode. LangChain4j documents that mode in
[Structured outputs](https://docs.langchain4j.dev/tutorials/structured-outputs).

## Spring AI capabilities

The table maps common Spring AI tasks onto LangChain4j. The APIs are not the same.

| Spring AI capability | LangChain4j | In this recipe |
| --- | --- | --- |
| `ChatClient` / chat model call | `ChatModel` and an `AiServices` interface | Checked with a stand-in model |
| Bean output / structured entity | AI Service method return type | Checked for one record |
| Tool and function calling | `@Tool` on a plain object passed to `AiServices.builder` | Checked for one method |
| Conversation memory | [Chat memory](https://docs.langchain4j.dev/tutorials/chat-memory) | Documented only |
| RAG / vector store advisor | [RAG](https://docs.langchain4j.dev/tutorials/rag) | Documented only |
| Streaming chat | [Response streaming](https://docs.langchain4j.dev/tutorials/response-streaming) | Documented only |
| Embeddings | `EmbeddingModel` and an embedding store | Documented only |
| MCP tools | [Model Context Protocol](https://docs.langchain4j.dev/tutorials/mcp) | Documented only |

Further reading that was not executed in this recipe:

- [Embedding models](https://docs.langchain4j.dev/category/embedding-models) and
  [embedding stores](https://docs.langchain4j.dev/tutorials/embedding-stores)
- [AI Services](https://docs.langchain4j.dev/tutorials/ai-services) for memory, retrieval, and streaming on the same interface
- [Non-blocking and reactive](https://docs.langchain4j.dev/tutorials/non-blocking) for `CompletableFuture` and `Flow.Publisher`
- The provider table in [language models](https://docs.langchain4j.dev/integrations/language-models) for which models
  implement tools, streaming, and JSON Schema

## What this guide checked

Verified with CoilBase 0.1.0 and LangChain4j 1.24.1 using a stand-in model. Tests cover chat, structured output, tool
execution and Jex application startup, HTTP handling and shutdown. No Spring dependencies were present.

See the [reproducible experiment](https://github.com/PVRLabs/experiments/tree/main/java/coilbase/langchain4j-recipe) for
the complete application, tests, dependency analysis and verification limitations.

Real model providers and Native Image were not tested. Rows marked "Documented only" are LangChain4j features to follow
from the links above.
