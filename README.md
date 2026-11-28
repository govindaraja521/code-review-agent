# Local Code Review Agent

A local Spring Boot web app with two agents: a code review agent that reports concrete bugs and risks, and a code generation agent that creates project-aware files from a feature request or fix description.

## Run it

Set the API key in your environment (do not add it to this repository):

```powershell
$env:OPEN_AI_PASS_KEY = "sk-your-key"
$env:OPEN_AI_BASE_URL = "https://api.openai.com/v1" # optional; this is the default
$env:OPEN_AI_MODEL = "gpt-4o-mini"                  # optional
mvn spring-boot:run
```

Open http://localhost:8080 and choose **Code review agent** or **Code generation agent**. Pick a project folder, then enter a review focus or describe the code change you want. The generation agent reads the existing project conventions and previews its output before writing anything. Click **Apply generated files to project** to write them; existing files get a neighboring `.bak` backup. The app reads and writes files on the machine running Spring Boot.

For backend requests, the generation agent can create controller, service, and repository/data access layers. If the request needs a database, it follows the project's existing persistence approach or adds a minimal setup with connection settings as placeholders in the project's configuration file.

## Source layout

Agent-specific Java code lives under `src/main/java/com/custom/agents`:

```text
com/custom/agents/
  code_generation/  Generation controller, service, and models
  code_review/      Review controller, services, and models
  common/           Shared scanning, project browsing, configuration, and API errors
  CodeReviewAgentApplication.java
```

## Configuration

`src/main/resources/application.properties` contains the shared OpenAI URL and sensible review-size limits. You can override each setting with environment variables:

| Environment variable | Purpose |
| --- | --- |
| `OPEN_AI_PASS_KEY` | Required OpenAI API key. |
| `OPEN_AI_BASE_URL` | Optional OpenAI-compatible API base URL. |
| `OPEN_AI_MODEL` | Model used for both agents. |
| `REVIEW_MAX_FILES` | Maximum source files included in one run. |
| `REVIEW_MAX_CHUNKS` | Maximum model requests per run. |

The scanner omits dependency, build, VCS, IDE, and binary files. A very large repository is split into a small number of bounded review scopes, and the UI makes any omissions visible.
