# Smart Campus Sensor & Room Management API

A RESTful web service built with **JAX-RS (Jersey 3.1.5)** on an embedded **Grizzly** HTTP server. The service exposes a campus-wide infrastructure management API for rooms, sensors, and historical sensor readings, following REST architectural principles with proper resource nesting, meaningful HTTP status codes, and a resilient error-handling strategy.

**Module:** 5COSC022W – Client-Server Architectures
**Base URI:** `http://localhost:8080/api/v1`

---

## 1. API Overview

The API models three primary entities:

- **Room** – a physical space on campus (id, name, capacity, list of sensor IDs assigned to it).
- **Sensor** – a device deployed inside a room (id, type, status, currentValue, roomId).
- **SensorReading** – an immutable historical measurement recorded by a sensor (id, timestamp, value).

Data is held exclusively in thread-safe in-memory data structures (`ConcurrentHashMap`, `CopyOnWriteArrayList`). No database or file persistence is used, as required by the specification.

### Resource map

| Method | Path                                  | Purpose                                                        |
| ------ | ------------------------------------- | -------------------------------------------------------------- |
| GET    | `/api/v1`                             | Discovery endpoint with metadata and HATEOAS links             |
| GET    | `/api/v1/rooms`                       | List all rooms                                                 |
| POST   | `/api/v1/rooms`                       | Create a new room (returns 201 + Location header)              |
| GET    | `/api/v1/rooms/{roomId}`              | Fetch a specific room                                          |
| DELETE | `/api/v1/rooms/{roomId}`              | Delete a room (blocked with 409 if it has sensors)             |
| GET    | `/api/v1/sensors`                     | List sensors, optionally filtered by `?type=`                  |
| GET    | `/api/v1/sensors/{sensorId}`          | Fetch a specific sensor                                        |
| POST   | `/api/v1/sensors`                     | Register a sensor (422 if `roomId` does not exist)             |
| DELETE | `/api/v1/sensors/{sensorId}`          | Delete a sensor and detach it from its room                    |
| GET    | `/api/v1/sensors/{sensorId}/readings` | Fetch reading history for a sensor                             |
| POST   | `/api/v1/sensors/{sensorId}/readings` | Append a reading and update the parent sensor's `currentValue` |

### Error handling

All error paths return a consistent JSON body shape (`status`, `error`, `message`, `timestamp`) produced by dedicated `ExceptionMapper` providers. A global `ExceptionMapper<Throwable>` acts as a safety net so that stack traces never leak to clients.

---

## 2. Build & Run Instructions

### Prerequisites

- Java 17 or newer (tested on Java 23)
- Apache Maven 3.8+
- Port 8080 available

### Build

From the project root:

```bash
mvn clean package
```

This produces a single executable JAR at `target/smart-campus-api.jar` containing all dependencies (shaded).

### Run

```bash
java -jar target/smart-campus-api.jar
```

You should see:

```
Smart Campus API is running
Discovery endpoint: http://localhost:8080/api/v1/
Press Ctrl+C to stop.
```

The service is now reachable at `http://localhost:8080/api/v1`.

### Stop the server

Press `Ctrl+C` in the terminal where the server is running.

---

## 3. Sample `curl` Commands

The five commands below exercise distinct parts of the API. (On Windows PowerShell, use `curl.exe` explicitly rather than the `curl` alias.)

### 3.1 Discovery endpoint

```bash
curl http://localhost:8080/api/v1
```

### 3.2 Create a room

```bash
curl -i -X POST http://localhost:8080/api/v1/rooms \
  -H "Content-Type: application/json" \
  -d '{"id":"LAB-101","name":"Physics Lab","capacity":30}'
```

Returns `201 Created` with a `Location: http://localhost:8080/api/v1/rooms/LAB-101` header.

### 3.3 Register a sensor inside that room

```bash
curl -i -X POST http://localhost:8080/api/v1/sensors \
  -H "Content-Type: application/json" \
  -d '{"id":"TEMP-001","type":"Temperature","status":"ACTIVE","currentValue":22.5,"roomId":"LAB-101"}'
```

### 3.4 Filter sensors by type

```bash
curl http://localhost:8080/api/v1/sensors?type=Temperature
```

### 3.5 Post a new reading (triggers the parent-sensor `currentValue` side effect)

```bash
curl -i -X POST http://localhost:8080/api/v1/sensors/TEMP-001/readings \
  -H "Content-Type: application/json" \
  -d '{"value":23.7}'
```

A subsequent `GET /api/v1/sensors/TEMP-001` will show `currentValue: 23.7`.

---

## 4. Project Structure

```
src/main/java/com/westminster/smartcampus/
├── Main.java                      Bootstraps the Grizzly HTTP server
├── SmartCampusApplication.java    @ApplicationPath("/api/v1") subclass
├── model/                         POJOs: Room, Sensor, SensorReading
├── store/                         Thread-safe in-memory stores
├── resource/                      JAX-RS resource classes
├── exception/                     Custom checked scenarios
├── mapper/                        ExceptionMapper providers
├── filter/                        Request/response logging filter
└── dto/                           Shared ErrorResponse shape
```

---

## 5. Conceptual Report

The following sections contain the written answers required by the coursework specification. Each answer corresponds to a question posed in a specific part of the brief.

---

### 5.1 (Part 1.1) JAX-RS Resource Lifecycle and In-Memory Data Synchronisation

By default, a JAX-RS resource class uses a request-scoped lifecycle. This means the server creates a new instance of the resource class for each incoming HTTP request and removes it after the response is sent. The resource class is only treated as a singleton if it is explicitly marked with @Singleton or registered as one in the Application class.
This behaviour is important when managing shared data. Any variables declared inside the resource class only exist for the duration of that request, so they cannot be used to permanently store data. Therefore, information that needs to remain available between requests, such as rooms and sensors, must be stored outside the resource class in a shared singleton data store.

When data is shared between multiple requests, thread safety becomes an important issue. The Grizzly server processes multiple requests at the same time using a thread pool, meaning different requests may access the same data simultaneously. Standard collections such as HashMap and ArrayList are not safe in this situation because concurrent access can cause data corruption or inconsistent results.
To solve this, thread-safe collections are used. Rooms and sensors are stored in ConcurrentHashMap objects inside singleton classes such as RoomStore and SensorStore. These allow multiple threads to read and write safely with good performance. Sensor reading histories are stored using CopyOnWriteArrayList, which is suitable for data that is read frequently and updated regularly.

For operations involving multiple shared data structures, such as registering a sensor and linking it to a room, small atomic operations are used instead of large synchronized blocks. This improves both safety and overall system performance.



---

### 5.2 (Part 1.2) The Value of Hypermedia (HATEOAS)

HATEOAS, which stands for Hypermedia As The Engine Of Application State, means that API responses should include useful links that help clients navigate the system. Instead of only returning raw data, the API response also tells the client what actions or resources are available next.

In this project, the discovery endpoint returns a _links object that contains links to the main resources of the API. Through this response, a client can identify available paths such as /rooms, /sensors, and /sensors/{sensorId}/readings without needing separate documentation.

This approach provides several advantages over static API documentation. Traditional documentation can become outdated if endpoints are changed, renamed, or new resources are added. In such cases, client applications using hard-coded URLs may stop working. 
With HATEOAS, clients simply follow the links provided by the server, making the system more flexible and easier to maintain.

It also improves usability, because developers can start from the root endpoint and navigate through the API step by step, similar to browsing a website. In addition, it improves security and maintainability by reducing the need for clients to store internal knowledge of the server structure. This means the API can evolve in the future with less risk of breaking existing clients.


---

### 5.3 (Part 2.1) Returning Full Objects vs. IDs in Collection Responses

When a collection endpoint such as GET /rooms returns the complete Room object for each item, the response includes all related information such as the room name, capacity, and assigned sensor IDs. This is useful for simple client applications because all required data can be retrieved in a single request, making it suitable for list views or dashboards.

However, this approach can become inefficient as the system grows. If there are many rooms and sensors, the response size increases significantly because each object contains multiple fields and nested lists. Larger responses require more bandwidth and increase JSON processing time, which may affect performance on mobile devices or slower networks.

An alternative approach is to return only resource IDs. This keeps responses smaller and faster to transfer, but the client must then send additional requests to retrieve detailed information for each item. This can lead to the N+1 request problem, where one initial request is followed by many extra requests, increasing server load and response time.
A practical solution often used in real systems is a hybrid approach. The collection endpoint returns a lightweight summary of each resource, such as the ID and key fields, while full details are available through individual resource endpoints. This reduces payload size while still giving clients useful information.

In this coursework, full objects are returned because the dataset size is small and this approach keeps the implementation simple. However, if the system were scaled to a larger real-world environment, using summary responses would be a sensible improvement.


---

### 5.4 (Part 2.2) Is the DELETE Operation Idempotent?

Idempotency means that performing the same operation multiple times has the same final effect on the server as performing it once. In this case, the DELETE /rooms/{roomId} operation is considered idempotent.
During the first request, the system checks whether the room exists, confirms that no sensors are attached, removes the room from storage, and returns 204 No Content. After this request, the room no longer exists.
If the same DELETE request is sent again, the room cannot be found, so the API returns 404 Not Found. Although the response code is different from the first request, the server state remains the same because the room was already deleted and is still absent.

This is important because HTTP idempotency is based on the final state of the server, not whether the response code stays identical. Repeating the request does not recreate the room, damage the system, or cause unwanted side effects.
Some APIs always return 204 No Content for repeated DELETE requests to simplify client handling. However, returning 404 Not Found can be more useful because it clearly indicates that the requested resource does not exist, which may help detect typing mistakes or invalid IDs.
Therefore, this implementation is idempotent because multiple identical DELETE requests leave the server in the same state: the room remains deleted.


---

### 5.5 (Part 3.1) Consequences of an `@Consumes` Media-Type Mismatch

The @Consumes(MediaType.APPLICATION_JSON) annotation on the sensor POST method specifies that the endpoint only accepts request bodies sent with the Content-Type: application/json header.
If a client sends data using another media type such as text/plain or application/xml, the JAX-RS framework will reject the request automatically and return HTTP 415 Unsupported Media Type. In this situation, the resource method is not executed.

This means the framework handles content-type validation before the request reaches the application logic. As a result, developers do not need to manually check whether the request format is JSON inside the method.
This provides several benefits. First, it improves safety because unsupported formats are blocked before deserialization takes place. Second, it keeps the method code cleaner, since the developer can assume that any accepted request body is valid JSON format. Third, it gives clear feedback to the client, because a 415 Unsupported Media Type response clearly indicates that the Content-Type header is incorrect.
Compared with a generic 400 Bad Request, this response is more accurate and easier for API users to understand and fix.

---

### 5.6 (Part 3.2) Why `@QueryParam` Is Preferable to Path Parameters for Filtering

Path parameters are normally used to identify a specific resource, while query parameters are used to filter, sort, or modify how a collection of resources is viewed. For this reason, filtering is better handled using query parameters.
For example, /sensors/TEMP-001 clearly refers to one specific sensor. However, using a path such as /sensors/type/CO2 suggests that CO2 is itself a separate resource, which is misleading. In reality, CO2 is only a condition used to filter the sensor collection.

Using path parameters for filtering also becomes difficult when multiple filters are needed. A path such as /sensors/type/CO2/status/ACTIVE becomes longer, harder to manage, and less flexible as more filters are added.
Query parameters solve this problem more effectively. For example:
/sensors?type=CO2&status=ACTIVE
This format is clear, scalable, and easy to extend with additional filters without changing the API structure.
Another advantage is that query parameters are widely recognised by browsers, caching systems, and other web tools as different views of the same resource collection. This means /sensors?type=CO2 and /sensors?type=Temperature are naturally treated as filtered versions of /sensors.

Therefore, using @QueryParam is the preferred RESTful design choice because it correctly represents filtering behaviour and provides greater flexibility for future expansion.


---

### 5.7 (Part 4.1) Architectural Benefits of the Sub-Resource Locator Pattern

A sub-resource locator is a JAX-RS method that uses @Path but does not include an HTTP method annotation such as @GET or @POST. Instead of returning a response directly, it returns another resource class. JAX-RS then continues processing the remaining part of the URI using that returned class.

In this API, SensorResource#getReadingResource handles the path /{sensorId}/readings and returns a SensorReadingResource object using the selected sensor ID.
One major benefit of this pattern is separation of concerns. SensorResource handles operations related to sensors, while all functionality related to sensor readings is managed inside SensorReadingResource. This keeps the code organised, easier to understand, and prevents one resource class from becoming too large.
Another benefit is shared context. The parent sensor ID is passed into the sub-resource, so every method inside SensorReadingResource already knows which sensor it belongs to. This avoids repeating @PathParam("sensorId") in every method and reduces duplicate code.

A third advantage is better testability. SensorReadingResource can be tested independently by creating an instance with a sample sensor ID. This makes unit testing simpler because the reading logic can be tested without needing the full JAX-RS routing system.
Overall, the sub-resource locator pattern improves code structure, maintainability, and scalability, especially as the API grows in size and complexity.


---

### 5.8 (Part 5.2) Why 422 Is More Semantically Accurate Than 404 for a Missing Reference in a Payload

The 404 Not Found status code is normally used when the requested URL does not match an existing resource on the server. In other words, it means the resource identified by the request URI cannot be found.
For example, if a client sends a POST request to /api/v1/sensors, the endpoint itself exists and is valid. However, if the JSON body contains a roomId such as "DOES-NOT-EXIST", the problem is not the URL. The issue is that the payload refers to a room that does not exist.

In this situation, 422 Unprocessable Entity is more accurate. It means the server understood the request, the JSON format is correct, and the syntax is valid, but the request cannot be processed because of invalid data.
This makes 422 the correct choice because:
•	The endpoint exists 
•	The request body is valid JSON 
•	Required fields are present 
•	Only the reference inside the payload is invalid 

Using 422 helps API users understand that the mistake is in the submitted data rather than the URL or routing configuration.
If 404 were used instead, developers might wrongly assume that the endpoint itself is missing. By using 422 for payload validation errors and reserving 404 for missing resources in the URL, the API becomes clearer, more professional, and easier to debug.


---

### 5.9 (Part 5.4) Cybersecurity Risks of Exposing Stack Traces

Returning a raw Java stack trace to external users creates a serious cybersecurity risk because it gives attackers useful internal information about the system.
First, stack traces often reveal the package and class structure of the application, such as com.westminster.smartcampus.resource.SensorResource. This can help attackers understand how the system is organised, what frameworks are being used, and how the application was built.

Second, stack traces may expose library names and versions such as Jersey, Jackson, or other dependencies. Attackers can compare these versions with known vulnerabilities listed in public CVE databases and search for possible exploits.
Third, stack traces may reveal server file paths such as deployment folders or directory locations. This information can help attackers identify weak points such as exposed files, backup folders, or path traversal targets.
Another major risk is that stack traces reveal application logic and control flow. By studying where errors occur, attackers may learn how validation works, where security checks happen, and how requests are processed internally. This knowledge can be used to craft more targeted attacks.

A safer approach is to use a global ExceptionMapper<Throwable>. This captures unexpected errors, logs the full stack trace internally for developers, and sends only a simple error response such as:
{
  "error": "Internal Server Error"
}
with HTTP status 500.
This approach protects sensitive system details while still allowing developers to diagnose issues securely.

---

### 5.10 (Part 5.5) Why Filters Are Superior to Inline `Logger.info()` Calls

Logging is a cross-cutting concern because it is needed across many parts of an application and is separate from the main business logic. For this reason, using logging filters is a better approach than placing Logger.info() statements manually inside every resource method.
If logging statements are written directly in each method, developers may forget to add them, use different formats, or log incomplete information. Over time, logs become inconsistent. Some endpoints may log request details, others may log only method names, and some may not log anything at all. This makes troubleshooting more difficult during errors or security incidents.
It also creates maintenance problems. If the log format needs to change or logs must be sent to another destination, every resource class would need to be updated manually, which is time-consuming and increases the chance of mistakes.
Using ContainerRequestFilter and ContainerResponseFilter in a single @Provider class solves these issues. The filters run automatically for every request and response handled by JAX-RS.
This provides several advantages:
•	Logging is applied consistently across the whole API 
•	Developers cannot accidentally forget logging in new endpoints 
•	The log format is standardised 
•	Changes only need to be made in one place 
•	Resource methods remain clean and focused on business logic 
This follows the same principle as middleware and interceptors used in other frameworks, where common tasks such as logging, authentication, and monitoring are handled centrally rather than duplicated in every controller.

---

## 6. Video Demonstration

The mandatory video demonstration accompanying this submission can be found at:

> **[VIDEO LINK PLACEHOLDER — replace with your Blackboard/upload link before submitting]**

The video walks through the Postman test collection, covering each of the five parts of the coursework, including the 201/Location headers on POST, the `@QueryParam` filtering on `/sensors`, the sub-resource navigation to `/sensors/{id}/readings`, and the full set of error responses (409, 422, 403, 500).

---


