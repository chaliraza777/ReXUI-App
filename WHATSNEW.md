## ReXUI App 1.1.51

**New**

- "How to set up payloads" in Settings: ready payloads to copy for V2Ray, SSH and OpenVPN and what to write in the app, in all languages
- The daily report comes at 12 at night and is about the day that has just ended
- The assistant does days and data in one sentence, and several users at once. It knows more: payloads, the device limit, what Disable does
- Settings shows the day of the last weekly backup

**Fixes**

- A backup saved from the server screen can not become an empty file when the phone is turned
- A server that was added with its IP no longer shows Offline when the panel gets the certificate of a domain
- A weekly backup that failed is tried again for that server, and said when it still fails
- An update on a slow server is waited for, it does not show Offline any more
- The assistant and "Update all" also see services that are stopped, not only crashed ones
- "Update Dubai" updates only that server
- The daily report is right on a day when a user was renamed or a backup was restored
- The assistant understands "do not", does not take a complaint for an order, and restarts the right service
- A changed certificate is not reported as "server offline"
- The expiry reminder names servers that did not answer, and tries again first
- The Alerts tab shows each server as soon as it answers
- Turning the phone keeps the forms, and an update that is running stays in view
- A new user who was made although the connection broke is not reported as failed
- Bulk actions name every user that did not work
- With the app lock, open boxes are hidden too. With "Hide screen" they are kept out of screenshots
- When notifications are blocked by the phone, the app says so and opens the right settings
- Opening an inbound does not change what is set there, and the clone of a switched-off inbound is off
- More names stay hidden from the AI, also names of servers
- The assistant: "remove the days / data" takes them away again, it never asks to delete the user
- The assistant says hello once, not every time its window opens
- A trial is never mixed up with the trial of another admin when the connection breaks (panel 2.1.27)
