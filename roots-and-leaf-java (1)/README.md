# Roots & Leaf — Online Shopping Cart (Java backend edition)

A shopping cart app (product catalog, cart drawer, quantity controls,
subtotal/tax/shipping totals, checkout) with a **real Java backend**
powering the cart logic, and the original HTML/CSS frontend calling it
over a small REST API.

## Why this runs on "any platform"

The backend is written using only classes built into the JDK itself
(`com.sun.net.httpserver`) — **no Maven, no Gradle, no internet download,
no external `.jar` dependencies.** This download ships **precompiled**
(`out/Server.class`), so all you need on the machine is a **Java Runtime
(JRE 11+)** — you do *not* need a full JDK or the `javac` compiler just
to run it. (A JDK is only needed if you want to edit `server/Server.java`
and rebuild it yourself — the scripts below handle that automatically
too, if one is available.)

If you don't have Java yet: [https://adoptium.net](https://adoptium.net)
has free installers for Windows/macOS/Linux.

## How to run it

**Windows:** double-click `run.bat`
**macOS / Linux:** open a terminal in this folder and run `./run.sh`
(first time only: `chmod +x run.sh`)

Either script runs the precompiled server in `out/`. Then open
**http://localhost:8000** in your browser — don't open `public/index.html`
directly as a file, since the page needs to talk to the running server.

That single running process serves both the frontend page and the API —
there's nothing else to start.

To stop the server, press `Ctrl+C` in the terminal window.

### Running by hand (no scripts)

```
java -cp out Server
```

Optionally pass a port: `java -cp out Server 8080`.

If you've edited `server/Server.java` and have a full JDK installed,
rebuild first: `javac -d out server/Server.java`.

## What's inside

```
roots-and-leaf-java/
├── run.sh              # start script for macOS/Linux
├── run.bat             # start script for Windows
├── out/
│   └── Server.class     # precompiled backend — just needs a JRE to run
├── server/
│   └── Server.java      # the source, only needed if you want to edit it
└── public/
    └── index.html        # frontend: markup, styles, and JS in one file
```

## The API

| Method | Path                | Body (form-encoded) | Returns                          |
|--------|---------------------|----------------------|-----------------------------------|
| GET    | `/api/products`     | —                     | full product catalog              |
| GET    | `/api/cart`         | —                     | current cart + totals             |
| POST   | `/api/cart/add`     | `id`                  | updated cart + totals             |
| POST   | `/api/cart/update`  | `id`, `qty`           | updated cart + totals (qty ≤ 0 removes the item) |
| POST   | `/api/cart/remove`  | `id`                  | updated cart + totals             |
| POST   | `/api/checkout`     | —                     | `{ "orderId": "RL-XXXXXX" }`, then clears the cart |

The cart is kept **in memory on the server**, one cart per browser
session (a `SESSIONID` cookie is set automatically on first request).
Restarting the server clears all carts — there's no database, since this
is a demo. If you want the cart to survive restarts (e.g. writing it to
a file or a real database like SQLite/H2), that's a natural next step —
just say the word.

## What's different from the plain-JS version

Product data, cart contents, and totals math (7% tax, $6.50 flat
shipping) now live on the server in `Server.java` instead of in the
browser. The frontend's JavaScript was rewritten to call the API with
`fetch()` for every cart action, instead of mutating a local JS object —
the UI and styling are otherwise unchanged.
