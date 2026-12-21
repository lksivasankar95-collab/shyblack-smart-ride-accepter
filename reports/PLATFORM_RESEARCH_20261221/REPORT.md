# Six-platform research: detection and accept from public sources (2026-12-21)

Labels: **UNIT** for tests, **SIMULATED** for test card texts. No platform below has been seen on a live offer
(none of the apps can be installed on the g45 and the driver has no accounts).

Method: each public APK was downloaded into an isolated scratch folder and only read with `aapt`
(`dump badging`, `dump --values resources`, `dump xmltree`) and `dexdump`. Nothing was installed or run.
Namma Yatri's driver app was also read from its open-source repository.

| Platform | Package (source) | Confirmed from a source | Still assumed (needs a live offer) |
|---|---|---|---|
| Namma Yatri | `in.juspay.nammayatripartner` (earlier phone 4.15.0; public APK 4.15.0) | Card layout `fragment_ride_request_item`: fare `#fare` is a PriceComponent (LinearLayout: "₹" TextView + value TextView, from dexdump), then `#per_km_fare`, Decline icon (contentDescription "Decline"), `#pickupDistance` "0.8km", `#tripDistance`, tip, `#ride_increment` "+" "10" (raise), `#ride_accept` container with text "Accept"; status texts "Accepted by another driver", "Cancelled by customer", "Assigning ride". Older overlay card (open source): "Pickup", "Accept Offer" (countdown "Accept Offer (n )", not clickable), "Decline", "Rate: ₹x/km", "Includes Pickup Charges ₹N", localised Accept Offer and Accept "Go To" in ta/hi/kn/te/ml/bn. | The accessibility text order of the new card (the parser relies on fare before per-km, and pickup before trip); localised text of the new card's "Accept" (only English base strings were in the APK read); multiple requests on screen at once. |
| Bharat Taxi | `in.mobility.bharattaxidriver` (public APK 4.15.2) | Same request card and strings as Namma Yatri (`accept_offer`, `accept_goto`, `decline`, `fragment_ride_request_item`, `ride_accept`). App Store developer: Moving Tech Innovations. | Same as Namma Yatri. |
| inDrive | `sinet.startup.inDriver` (earlier phone 5.197.0; public APK 5.197.0) | Accept button "Accept for {price}" (hi "{price} के लिए स्वीकारें", ta "{price}-க்கு ஏற்றுக்கொள்ளவும்"); counter-bids "Offer {price}", "Offer", "Offer your fare"; "Skip"; a quick-bid variant "Press and hold the button to accept the order". Bid model: the passenger picks among drivers, so a tap is an offer, not a guaranteed ride. | Card layout and fare/pickup text (Compose UI, no layout in the APK); whether "Accept for" is a plain click (press-and-hold variant cannot be done with an accessibility click). |
| Jugnoo | `product.clicklabs.jugnoo.driver` (public APK 5.2.7) | Request card `list_item_driver_request_new`: "Accept Request", "Cancel", pickup "N Km away", "Estimated Fare:", "Estimated Distance: %s", bid section "Offer your fare amount", "−"/"Reduce by 10%", "+"/"Increase by 10%". Bid screen `fragment_bid_request`: accept button, "Raise", "Skip", "Accept for". Wake-up card: "Accept Ride", "Cancel". | Exact runtime text of fare and distance fields; the currency symbol; which accept button a live card shows. |
| RedTaxi | `com.ind.redtaxi.driverapp` (public APK 4.0.3) | Strings (English and Tamil): "Accept" (ஏற்றுக்கொள்க), "Decline" (நிராகரிக்கவும்), "%.1f km away" (கி.மீ தொலைவில்), "Estimated Ride Fare", "₹%s/km", "Bid", "Accepted by another driver", "Request removed". Driver terms: accept before a timer; too many missed requests lock the account. | Card layout and line order (Compose UI, no layouts in the APK); which distance is the pickup. |
| Porter | `com.theporter.android.driverapp` (earlier phone 5.177.0) | Public reviews only: about 10 s to accept; the card shows payout and drop. | Everything else: the APK was not on the public mirror and no screenshot was found. Labels stay the earlier generic prototype. |

## Rules written (all fail closed)

- Accept only on an exact accept label from the app's own strings, or the shared allow-list.
- Never on counter-bid controls ("Offer …", "Raise", "+10", "Increase/Reduce by 10%", "Bid", "+₹N"), on "Decline", "Skip" or "Cancel", or on a disabled or countdown button.
- inDrive and Jugnoo: "Accept for ₹N" is accepted as taking the shown price.
- Namma Yatri / Bharat Taxi:
  - Fare is the first "₹"+number pair, and only if a second pair (per-km) is smaller. Otherwise the fare is ambiguous and the offer is never accepted.
  - Pickup is the first of exactly two bare "N km" lines, and only on that card shape. Otherwise the labelled parser decides; it never guesses.
- RedTaxi: Tamil "தொலைவில்" is read as "away" and "/கி.மீ" as "/km", inside the RedTaxi adapter only.
- All six are off by default (Flutter default and, new in this change, the native default when no setting is saved).

## Sources

- Namma Yatri open source, commit b13362bf (Frontend/ before its removal on 2026-07-14):
  <https://github.com/nammayatri/nammayatri/tree/b13362bf605c115b7fd48a48b40a0b0f100fba55/Frontend/android-native/mobility-app>
- Public APKs via APKPure (`d.apkpure.net/b/APK/<package>`), read locally with aapt/dexdump: Namma Yatri Partner 4.15.0, Bharat Taxi Driver 4.15.2, Jugnoo Drivers 5.2.7, Red Taxi Driver 4.0.3, inDrive 5.197.0.
- Bharat Taxi App Store listing (developer): <https://apps.apple.com/in/app/bharat-taxi-ride-booking-app/id6755764004>
- RedTaxi driver terms: <https://www.redtaxi.co.in/drivers-terms-and-conditions>
- Porter Driver Partner listing and reviews: <https://play.google.com/store/apps/details?id=com.theporter.android.driverapp>; <https://medium.com/@ananyaad1707/i-was-a-porter-delivery-partner-for-a-few-hours-9e4ed4c51b4d>
- inDrive drivers guide: <https://blog.indrive.com/article/drivers-101-how-to-use-our-app>
- Jugnoo dispatcher guide: <https://help.jugnoo.io/index.php/taxi-addons/dispatcher-module-guide/>
