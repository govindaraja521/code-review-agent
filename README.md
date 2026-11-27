# Local Code Review Agent

A local Spring Boot web app that scans a repository folder you select, sends reviewable source files to OpenAI, and presents concrete bugs and risks with file and line references.

## Run it

Set the API key in your environment (do not add it to this repository):

```powershell
$env:OPEN_AI_PASS_KEY = "sk-your-key"
$env:OPEN_AI_BASE_URL = "https://api.openai.com/v1" # optional; this is the default
$env:OPEN_AI_MODEL = "gpt-4o-mini"                  # optional
mvn spring-boot:run
```

Open http://localhost:8080 and paste an absolute folder path, for example `C:\work\my-service`. The app reads files on the machine running Spring Boot; it never uploads a folder unless you start a review.

## Configuration

`src/main/resources/application.properties` contains the shared OpenAI URL and sensible review-size limits. You can override each setting with environment variables:

| Environment variable | Purpose |
| --- | --- |
| `OPEN_AI_PASS_KEY` | Required OpenAI API key. |
| `OPEN_AI_BASE_URL` | Optional OpenAI-compatible API base URL. |
| `OPEN_AI_MODEL` | Model used for reviews. |
| `REVIEW_MAX_FILES` | Maximum source files included in one run. |
| `REVIEW_MAX_CHUNKS` | Maximum model requests per run. |

The scanner omits dependency, build, VCS, IDE, and binary files. A very large repository is split into a small number of bounded review scopes, and the UI makes any omissions visible.
