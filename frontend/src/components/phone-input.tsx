"use client";

import {
  AsYouType,
  getCountries,
  getCountryCallingCode,
  parsePhoneNumberFromString,
  type CountryCode,
} from "libphonenumber-js";
import { ChevronDown } from "lucide-react";
import { cn } from "@/components/ui";

export const DEFAULT_PHONE_COUNTRY: CountryCode = "IN";

export interface PhoneValue {
  country: CountryCode;
  /** National number as typed, digits only. */
  digits: string;
}

export const EMPTY_PHONE: PhoneValue = { country: DEFAULT_PHONE_COUNTRY, digits: "" };

/** Fixed locale so server and client render the same names. */
const regionNames = new Intl.DisplayNames(["en"], { type: "region" });

const COUNTRIES = getCountries()
  .map((code) => ({ code, name: regionNames.of(code) ?? code, dial: getCountryCallingCode(code) }))
  .sort((a, b) => a.name.localeCompare(b.name));

/** E.164 (`+919876543210`) when the number is valid for its country, else null. processing-service re-validates. */
export function phoneToE164(value: PhoneValue): string | null {
  if (!value.digits) return null;
  const parsed = parsePhoneNumberFromString(value.digits, value.country);
  return parsed?.isValid() ? parsed.number : null;
}

/** Splits a stored E.164 number back into country + national digits (for editing an existing phone). */
export function phoneFromE164(e164: string | null | undefined): PhoneValue {
  const parsed = e164 ? parsePhoneNumberFromString(e164) : undefined;
  return parsed?.country ? { country: parsed.country, digits: "" } : EMPTY_PHONE;
}

/** Country picker plus national number, formatted as you type. Pasting `+<code>…` switches the country. */
export function PhoneInput({
  value,
  onChange,
  id,
}: {
  value: PhoneValue;
  onChange: (value: PhoneValue) => void;
  id?: string;
}) {
  const formatted = value.digits ? new AsYouType(value.country).input(value.digits) : "";

  function handleInput(raw: string) {
    if (raw.trim().startsWith("+")) {
      const typer = new AsYouType();
      typer.input(raw);
      const country = typer.getCountry();
      const national = typer.getNationalNumber();
      if (country) {
        onChange({ country, digits: national });
        return;
      }
    }
    let digits = raw.replace(/\D/g, "").slice(0, 17);
    // Backspace over a space or bracket leaves the digits unchanged; drop the digit before it instead.
    if (digits === value.digits && raw.length < formatted.length) {
      digits = digits.slice(0, -1);
    }
    onChange({ country: value.country, digits });
  }

  return (
    <div
      className={cn(
        "flex w-full items-stretch rounded-lg border border-line bg-panel text-sm text-fg",
        "focus-within:border-primary focus-within:ring-2 focus-within:ring-primary/30",
      )}
    >
      <div className="relative flex shrink-0 items-center border-r border-line">
        <span className="pointer-events-none flex items-center gap-1 pl-3 pr-7 font-medium">
          {value.country} +{getCountryCallingCode(value.country)}
        </span>
        <ChevronDown className="pointer-events-none absolute right-2 size-3.5 text-muted" />
        <select
          aria-label="Country code"
          value={value.country}
          onChange={(e) => onChange({ country: e.target.value as CountryCode, digits: value.digits })}
          className="absolute inset-0 cursor-pointer opacity-0"
        >
          {COUNTRIES.map((c) => (
            <option key={c.code} value={c.code}>
              {c.name} (+{c.dial})
            </option>
          ))}
        </select>
      </div>
      <input
        id={id}
        type="tel"
        autoComplete="tel-national"
        inputMode="tel"
        value={formatted}
        onChange={(e) => handleInput(e.target.value)}
        placeholder="Phone number"
        className="min-w-0 flex-1 rounded-r-lg bg-transparent px-3 py-2 placeholder:text-muted focus:outline-none"
      />
    </div>
  );
}
