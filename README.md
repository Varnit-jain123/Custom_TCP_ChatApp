# 🚀 Custom TCP Chat Architecture

Welcome to the **Custom TCP Chat Architecture**! This is a fully functional, multi-threaded, and cloud-hosted Chat Application built entirely from scratch in Java.

Instead of relying on high-level networking libraries (like WebSockets, Netty, or Spring Boot) that hide the heavy lifting, this project was designed from the ground up to handle raw TCP sockets directly. It demonstrates a deep understanding of low-level networking, thread synchronization, memory management, and modern protocol design.

> **Try the 1-Click Client:** Download `ChatClient-v1.1.zip` from [GitHub Releases](https://github.com/Varnit-jain123/Custom_TCP_ChatApp/releases/latest), extract it, and run `run-client.bat` (requires Java).

## ✨ The Core Philosophy

When dealing with raw `InputStream` and `OutputStream` in Java, developers often run into the "Read-Ahead Buffer" problem. If you mix character reading with raw byte reading, bytes get stolen from the stream, corrupting the data.

To solve this, I engineered a **Custom Chunked Byte-Streaming Protocol**. Instead of just throwing data at the socket, this protocol explicitly packages the data into chunks, sends the exact byte length first (`length#`), and reads exactly that many bytes on the other end. This guarantees that large messages (like images or long texts) never cause memory overflows and never corrupt the stream.

## 🛠️ Key Technical Features

### 1. Dual-Socket Bi-Directional Pipeline
Every client connection actually establishes *two* independent TCP sockets:
* **Port 5050 (PipeLine2Receive):** Dedicated entirely to listening for incoming bytes.
* **Port 4040 (PipeLine2Send):** Dedicated entirely to transmitting outgoing bytes.
This guarantees true asynchronous, full-duplex communication without the read/write streams ever blocking each other.

### 2. GSON Data Serialization
The application protocol has been modernized from legacy string-concatenation to a fully structured JSON architecture. Every network payload is encapsulated in a strongly typed `Message` object and serialized seamlessly using Google's **Gson** library. 

### 3. Zero-CPU Idle Threading
Instead of using inefficient `while(true)` busy-loops that consume 100% of your CPU when waiting for messages, the `PipeLine2Send` thread implements low-level Java thread synchronization using `wait()` and `notify()`. The thread goes completely to sleep (0% CPU) until a new message is added to the queue, instantly waking it up to transmit the data.

### 4. Containerized Cloud Server (Docker & AWS)
Real-world backend servers don't run on local monitors. I built a `HeadlessChatServerApp` version of the server that strips away all GUI elements, logging directly to the console. It is fully containerized with Docker, meaning it can be deployed to AWS, DigitalOcean, or any cloud provider in seconds.

### 5. Unified Java Swing Client UI
The client side features a beautifully designed, single-window UI using Java Swing. 
* **Dynamic Sidebar:** A real-time list of online users on the right side.
* **CardLayout Engine:** When you double-click a user (or when they message you), their chat box seamlessly pops up in the center of the screen without opening annoying new windows. It preserves your entire chat history perfectly as you swap between conversations.

### 6. Dynamic DNS (DuckDNS) & Automatic Local Fallback
Instead of hardcoding dynamic AWS EC2 IP addresses in source code, the client reads `server.host` from `config.properties` at startup (configured with DuckDNS: `mychatserver123.duckdns.org`). If `config.properties` is missing/empty or the remote host is unreachable (within a 3-second connect timeout), `ChatClientApp` automatically falls back to `localhost` so local testing works out of the box without recompiling.

### 7. MySQL User Registration, Chat History & Offline Messaging
Instead of static file-only credentials, the server uses a shared MySQL store (`UserStore`) via JDBC with `PreparedStatement`:
* **Dynamic Registration:** New users can sign up directly from the **Register** dialog on the login screen (`REGISTER` / `REGISTER_SUCCESS` / `REGISTER_FAIL`).
* **Online & Offline Presence:** The sidebar displays all registered users with real-time `(online)` / `(offline)` status.
* **Persistent Chat History & Offline Messages:** Every message is persisted in MySQL (`messages` table). Opening any user's chat loads full conversation history (`GET_HISTORY` / `CHAT_HISTORY`), and messages sent to offline users are stored for when they log back in.
* **Clear Chat History:** Each conversation window includes a **Clear Chat** button (`CLEAR_CHAT` / `CLEAR_CHAT_SUCCESS`) to wipe conversation history from both the UI and MySQL.

### 8. Data Encryption & Password Hashing (`CryptoUtil`)
* **AES-256-GCM Message Encryption:** Messages are encrypted on the client with `AES/GCM/NoPadding` (12-byte random IV per message) before transmission over TCP and stored encrypted at rest in MySQL.
* **SHA-256 Password Hashing:** User passwords are hashed with SHA-256 before being stored in the `users` table.

### 9. Encrypted File & Image Sharing (Lightweight Transfer)
* **Attach & Send (up to 5 MB):** Users can attach files or images via the **Attach** button; payloads are Base64-encoded and AES-256-GCM encrypted over TCP (`FILE`).
* **Lightweight MySQL Footprint:** Binary file data is streamed directly to online recipients rather than bloating MySQL, while only a compact encrypted `[Sent file: ...]` log is saved in chat history.
* **Manual Save Location:** Received files are held in memory until the recipient clicks **Save File** to choose their preferred folder via `JFileChooser`.

---

## ☁️ Live on the Cloud (AWS)

This project isn't just local—it is **currently deployed and live on the AWS Cloud!** 

The headless server has been containerized with Docker and is actively running on an Amazon EC2 instance. This means that if you download the client code and enter the public IP address, you can seamlessly connect and chat with anyone else in the world, in real-time, with zero latency. 

It is a fully realized, production-ready, global architecture!

---

## 💻 How to Run Locally

If you want to run the code manually to test changes or host the server on your own computer, you have two options for the server:

### 1. Start the Server + MySQL (via Docker Compose)
The easiest way to run the server with MySQL is via `docker-compose.yml`:
```powershell
docker compose up -d
```

### 2. Start the Server (via Source Code)
Copy `db.properties.example` to `db.properties`, set your local MySQL password, then compile and run:
```powershell
javac -cp ".;lib/*" chatapp/core/*.java chatapp/shared/*.java chatapp/server/*.java
java -cp ".;lib/*" chatapp.server.ChatServerApp
```

**2. Start the Client:**
Open a new terminal window to act as a user.
```powershell
javac -cp ".;lib/*" chatapp/core/*.java chatapp/shared/*.java chatapp/client/*.java
java -cp ".;lib/*" chatapp.client.ChatClientApp
```

*(By default, the client reads `server.host` from `config.properties`—set to `mychatserver123.duckdns.org` for the AWS EC2 server—and automatically falls back to `localhost` if `config.properties` is missing or the remote host is unreachable. You can also edit `config.properties` or type any host/IP directly in the login window without recompiling).*

---

## 📂 Project Architecture

```mermaid
flowchart LR
    C["Swing Client (ChatClientApp)"] -->|Reads server.host| CFG["config.properties"]
    C -->|Dual TCP 5050 & 4040| DNS["DuckDNS (mychatserver123.duckdns.org)"]
    DNS -->|Resolves Public IP| EC2["AWS EC2 Docker (HeadlessChatServerApp)"]
    EC2 -->|JDBC| DB["MySQL 8.0 (users & messages)"]
    C -.->|Fallback if unreachable| LOC["Local Server (localhost)"]
```

The codebase is modularized like a professional enterprise application:
* **`chatapp.core`**: The low-level networking engine (`PipeLines`, `Server`, `Client`, `Job`). It doesn't know anything about "chatting"—it just guarantees bytes are moved safely.
* **`chatapp.shared`**: Contains the protocol definitions (`Protocol`), JSON `Message` model, and `CryptoUtil` (AES-256-GCM & SHA-256).
* **`chatapp.server`**: The application layer (`ChatServerApp`, `HeadlessChatServerApp`, `UserStore`) that manages MySQL authentication/registration, user presence, message persistence, and routing.
* **`chatapp.client`**: The presentation layer that handles the Swing GUI, user inputs, and renders the chat boxes seamlessly on the EDT.

---
*Built from scratch with Java, Sockets, and Threading.*