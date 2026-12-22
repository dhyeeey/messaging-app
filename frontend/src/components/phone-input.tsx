"use client";

import {
  AsYouType,
  getCountries,
  getCountryCallingCode,
  parsePhoneNumberFromString,
  type CountryCode,
} from "libphonenumber-js";
import { useId, useRef, useState } from "react";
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

/** Normalize valid national numbers to E.164 before server validation. */
export function phoneToE164(value: PhoneValue): string | null {
  if (!value.digits) return null;
  const parsed = parsePhoneNumberFromString(value.digits, value.country);
  return parsed?.isValid() ? parsed.number : null;
}

/** Start a replacement with the previous country and an empty national number. */
export function phoneFromE164(e164: string | null | undefined): PhoneValue {
  const parsed = e164 ? parsePhoneNumberFromString(e164) : undefined;
  return parsed?.country ? { country: parsed.country, digits: "" } : EMPTY_PHONE;
}

function CountryPicker({ country, onChange }: { country: CountryCode; onChange: (code: CountryCode) => void }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const label = useId();
  const [query, setQuery] = useState("");
  const term = query.trim().toLowerCase();
  const matches = COUNTRIES.filter(({ name, dial, code }) =>
    name.toLowerCase().includes(term) || code.toLowerCase() === term || ("+" + dial).includes(term));
  return (
    <>
      <button type="button" aria-label={`Country code ${country} +${getCountryCallingCode(country)}`}
        aria-haspopup="dialog" className="flex shrink-0 cursor-pointer items-center gap-1 border-r border-line px-3 font-medium"
        onClick={() => { setQuery(""); dialog.current?.showModal(); }}>
        {country} +{getCountryCallingCode(country)} <ChevronDown className="size-4 text-muted" />
      </button>
      <dialog ref={dialog} aria-labelledby={label}
        className="m-auto w-[min(90vw,23rem)] rounded-2xl bg-panel p-4 text-fg shadow-xl backdrop:bg-black/40">
        <div className="mb-4 flex items-center justify-between">
          <h3 id={label} className="font-semibold">Choose country or region</h3>
          <button type="button" onClick={() => dialog.current?.close()} className="cursor-pointer text-primary">Close</button>
        </div>
        <input autoFocus type="search" value={query} aria-label="Search countries" placeholder="Country or calling code"
          className="mb-2 w-full rounded-lg bg-surface p-3"
          onKeyDown={(e) => {
            if (e.key === "Enter") {
              e.preventDefault();
              const first = matches[0];
              if (first) { onChange(first.code); dialog.current?.close(); }
            }
          }}
          onChange={(e) => setQuery(e.target.value)} />
        <div className="h-[min(50dvh,22rem)] overflow-y-auto">
          {!matches.length && <p className="p-3 text-muted">No matches</p>}
          {matches.map(({ code, name, dial }) => (
            <button type="button" key={code}
              className="flex w-full cursor-pointer justify-between gap-2 rounded-lg p-3 text-left hover:bg-hover focus:bg-hover"
              onClick={() => { onChange(code); dialog.current?.close(); }}>
              {name} <span className="text-muted">+{dial}</span>
            </button>
          ))}
        </div>
      </dialog>
    </>
  );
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
      <CountryPicker country={value.country} onChange={(country) => onChange({ country, digits: value.digits })} />
      <input
        id={id}
        aria-label="Phone number"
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
