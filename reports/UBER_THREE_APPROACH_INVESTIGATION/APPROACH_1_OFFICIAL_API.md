# Approach 1: official Uber integration

## Evidence (official documentation, read 2026-12-14)
| Source | Finding |
|---|---|
| [Drivers API introduction](https://developer.uber.com/docs/drivers/introduction) | "With the driver's permission, you can use trip data, payments, ratings, and more". Use areas: Profile, Payments, Trips (analytics and rewards). "Access to the Driver API is currently limited. If you are interested in using this API, apply for access" |
| [Drivers API reference](https://developer.uber.com/docs/drivers/references/api) | The complete endpoint table: `POST /v2/token`, `GET /v1/partners/me` (profile), `GET /v1/partners/payments`, `GET /v1/partners/trips` (trip history) |
| [Drivers API scopes](https://developer.uber.com/docs/drivers/guides/scopes) | Only `partner.accounts` (profile), `partner.payments` (payments), `partner.trips` ("trip history"). All read-only; **no write scope** |
| [API terms of use](https://developer.uber.com/docs/drivers/terms-of-use) | General API terms (Jan 2021). No driver-automation grant; prohibits circumventing API limitations "except as approved in writing by Uber" |

Not confused with: the rider Ride Requests API (a passenger requesting a ride), Uber Direct / Eats (merchants), or Uber Freight.

## Assessment
| Item | Result |
|---|---|
| Technical feasibility | **None.** No endpoint retrieves incoming offers or accepts one. Trips are history only |
| Platform permission | Driver API needs Uber's approval (limited access); even with approval it is read-only |
| Required access | An Uber partnership granting a dispatch/acceptance capability. Uber does not publish one |
| Implementation requirements | n/a |
| Test method | Documentation review. No API call was made (no credentials, and nothing to call) |
| Failure reason | No documented, authorized acceptance endpoint exists. None was invented |

Not checked: Change Log, FAQ, Sandbox and EU terms pages. They do not change the endpoint and scope lists above.

## Verdict: **BLOCKED**
