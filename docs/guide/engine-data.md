# Engine data and faults

With an OBD2 adapter (**Settings › OBD2**) the dashboard shows rpm on the rev bar, coolant temperature and battery voltage. Coolant is blue below 60 °C, then white, and red from the warning temperature on (105 °C by default); the battery is red below 12.5 V or above 14.7 V. If the adapter stops answering, for example with the ignition off, the values go away after a few seconds.

```{figure} ../images/obd2-live.webp
:alt: Dashboard with OBD2 data

Dashboard with OBD2 data (example values)
```

Northstar reads the fault memory of the engine control after the engine has run for two minutes. A fault counts only when it is reported twice in a row. The engine lamp on the dashboard is light grey without a fault and yellow with one.

```{figure} ../images/obd2-fault-lamp.webp
:alt: Engine lamp in yellow

Engine lamp in yellow: a fault is stored
```

Tap the lamp to open **Engine fault** with the codes and a short description. If the adapter is not connected, the codes shown are the last ones read.

```{figure} ../images/obd2-fault-codes.webp
:alt: Fault codes with description

Fault codes with description
```

**Clear …** deletes the fault memory after a confirmation. Note the codes for the workshop first. A fault that is still there comes back after a few minutes of riding. If clearing fails, stop the engine, leave the ignition on and try again.

```{figure} ../images/obd2-fault-clear.webp
:alt: Question before the fault memory is cleared

Clearing the fault memory
```

```{warning}
If the bike runs badly or the warning lamp of the bike blinks, stop and have it checked.
```
