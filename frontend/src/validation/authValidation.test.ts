import { describe, expect, it } from "vitest";

import {
  hasErrors,
  validateEmail,
  validateNewPassword,
  validateSignin,
  validateSignup,
  validateUsername,
} from "./authValidation";

describe("authValidation", () => {
  it("requires a username on sign in", () => {
    const errors = validateSignin({ username: "  ", password: "secret123" });
    expect(errors.username).toBe("Username is required");
    expect(errors.password).toBeUndefined();
  });

  it("requires a password on sign in", () => {
    const errors = validateSignin({ username: "alice", password: "" });
    expect(errors.password).toBe("Password is required");
    expect(hasErrors(errors)).toBe(true);
  });

  it("accepts a complete sign in payload", () => {
    expect(validateSignin({ username: "alice", password: "secret123" })).toEqual({});
  });

  it("rejects invalid email addresses", () => {
    expect(validateEmail("not-an-email")).toBe("Email must be a valid address");
    expect(validateEmail("missing@tld")).toBe("Email must be a valid address");
    expect(validateEmail("  ")).toBe("Email is required");
    expect(validateEmail("alice@example.com")).toBeUndefined();
  });

  it("enforces username length bounds", () => {
    expect(validateUsername("ab")).toMatch(/between 3 and 50/);
    expect(validateUsername("")).toBe("Username is required");
    expect(validateUsername("alice")).toBeUndefined();
  });

  it("enforces a minimum password length of 8", () => {
    expect(validateNewPassword("short")).toMatch(/between 8 and 128/);
    expect(validateNewPassword("")).toBe("Password is required");
    expect(validateNewPassword("longenough")).toBeUndefined();
  });

  it("requires the repeated password to match", () => {
    const errors = validateSignup({
      username: "alice",
      email: "alice@example.com",
      password: "secret123",
      confirmPassword: "secret124",
    });
    expect(errors.confirmPassword).toBe("Passwords do not match");
  });

  it("requires the repeated password to be present", () => {
    const errors = validateSignup({
      username: "alice",
      email: "alice@example.com",
      password: "secret123",
      confirmPassword: "",
    });
    expect(errors.confirmPassword).toBe("Please repeat the password");
  });

  it("accepts a complete sign up payload", () => {
    expect(
      validateSignup({
        username: "alice",
        email: "alice@example.com",
        password: "secret123",
        confirmPassword: "secret123",
      }),
    ).toEqual({});
  });

  it("reports every invalid sign up field at once", () => {
    const errors = validateSignup({
      username: "",
      email: "bad",
      password: "short",
      confirmPassword: "short",
    });
    expect(Object.keys(errors).sort()).toEqual(["email", "password", "username"]);
  });
});
