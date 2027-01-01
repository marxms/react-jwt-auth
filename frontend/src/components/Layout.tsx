import { Outlet } from "react-router-dom";

import Navbar from "./Navbar";

/** Application shell: navbar plus routed page content. */
export default function Layout() {
  return (
    <div className="app">
      <Navbar />
      <main className="content">
        <Outlet />
      </main>
    </div>
  );
}
