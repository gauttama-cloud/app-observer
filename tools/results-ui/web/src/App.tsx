import Router, { Route } from "preact-router";
import { Compare } from "./pages/Compare";
import { SessionDetail } from "./pages/SessionDetail";
import { SessionList } from "./pages/SessionList";

const base = (import.meta.env.BASE_URL || "/").replace(/\/$/, "");

export function App() {
  return (
    <div class="shell">
      <Router>
        <Route path={`${base}/`} component={() => <SessionList base={base || ""} />} />
        <Route
          path={`${base}/session/:id`}
          component={(props: { id: string }) => (
            <SessionDetail id={props.id} base={base || ""} />
          )}
        />
        <Route path={`${base}/compare`} component={() => <Compare base={base || ""} />} />
        <Route default component={() => <SessionList base={base || ""} />} />
      </Router>
    </div>
  );
}
