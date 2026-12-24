# Order dashboard

Angular standalone app for the event-driven order platform. It signs in with Keycloak using the authorization code flow and PKCE, then calls the order, payment, inventory, and notification APIs with the access token.

Customers place orders and follow saga status. Admins also see recent orders, cancelled orders, and dead-letter messages, and can replay a dead letter.

Local URL after `docker compose up --build`: `http://localhost:4200`.

Demo users are documented in the root README.

```bash
npm ci
npm test -- --watch=false
npm run build
```
