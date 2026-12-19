# 🎮 Game Ops Platform - Main Service

The Main Service is the core business logic engine of the GameOps Platform. It handles content management, game data, and administrative operations.

## ⚙️ Architecture: Trust-Based Security

This service operates behind the **API Gateway**. It does not communicate with Keycloak directly for every request. Instead, it relies on the Gateway to:
1. Validate the JWT.
2. Extract user identity.
3. Pass sanitized information via HTTP headers.

### Security Implementation
* **`GatewayHeadersAuthFilter`**: A custom security filter that intercepts incoming requests, reads `X-User-Id` and `X-User-Roles`, and populates the `SecurityContext`.
* **RBAC**: Enforces internal security using standard Spring Security annotations (e.g., `@PreAuthorize`).
* **Role Prefixing**: Automatically prepends `ROLE_` to authorities received from the Gateway to stay compatible with Spring's `hasRole()` checks.

---

## 🔐 Internal Security Mapping

Downstream headers are mapped to Spring Security Authorities:

| Header | Description | Mapping |
| :--- | :--- | :--- |
| `X-User-Id` | Unique user UUID | Set as `Principal` |
| `X-User-Roles` | Raw roles from Keycloak | Converted to `ROLE_<name>` |

**Example of usage in Controller:**
```java
@GetMapping("/admin/test")
@PreAuthorize("hasRole('admin')")
public ResponseEntity<?> adminAction() {
    return ResponseEntity.ok("Access granted to admin");
}
```

## 📡 API Endpoints (v1)
| Path | Access | Description |
| :--- | :--- | :--- |
| `GET /api/v1/public/**` | PermitAll | Publicly available content |
| `GET /api/v1/admin/test` | ROLE_admin ROLE_superadmin | Diagnostic endpoint for RBAC verification |
| `ANY /api/v1/**` | Authenticated | Generic protected resources |

## 🛠 Tech Stack
Framework: Spring Boot 3.5 (Servlet Stack)
Security: Spring Security (Custom Header Filter)
Observability: Micrometer + Actuator (Health & Metrics)

## 🚀 Development & Integration
### Prerequisites
The service requires the API Gateway to be running for proper authentication. Direct calls will fail to authenticate unless headers are manually mocked (for testing purposes).
### Running in Docker
```java
# Handled by the Infrastructure repository
docker compose up -d main-service
```
### Local DebuggingIf running locally, ensure the service points to the correct database (configured in application-dev.yml or via env variables).

## Screenshot recognition (local R&D)

The Docker image includes Tesseract 5, Leptonica and the English, Russian and Japanese models.
To update the service in a running local stack, run `docker compose up -d --build main-service`
from `game-platform-infra`. No local model folder or extra volume is needed.

For a Windows run outside Docker, run `./scripts/setup-ocr.ps1` once in PowerShell. The script downloads the English,
Russian and Japanese [tessdata_fast 4.1.0 models](https://github.com/tesseract-ocr/tessdata_fast/tree/4.1.0)
and checks their SHA-256 hashes. The models stay in the local `tessdata` folder, outside Git.
Start the service from its project folder or set `TESSDATA_PREFIX` to the full path of the folder
that contains the three `.traineddata` files. On Linux, install native Tesseract 5 and Leptonica
libraries as well.

Admins can send one PNG or JPEG as the multipart field `file` to
`POST /api/v1/admin/recognition/scan`. The limits are 5 MB, 12 megapixels and 8192 pixels per side.
Send the next image after the previous scan finishes.

The response includes `fileName`, `width`, `height`, `fileSizeBytes`, `engine`, `languages`,
`processingTimeMs` and `rawText`. Display `rawText` as plain text with its original line breaks.
The engine reads the full image and may return an empty string. The service does not store scans.
Invalid files return HTTP 400, large uploads return 413 and a busy or unavailable engine returns 503.

## 📝 Diagnostic Response
The `/admin/test` endpoint returns a detailed diagnostic JSON:
`authCheck`: Boolean flags for `isAdmin/isSuperadmin`.
`userId`: The UUID extracted from headers.
`roles`: The full list of processed `ROLE_` authorities.
