# Group ride over LoRa

With a Meshtastic LoRa node per rider, the group sees each other on the map and can send quick messages and a meeting point – without mobile network, account or server. Each tablet connects to its own node by Bluetooth.

```{admonition} Not yet tested on a ride
:class: warning

The group ride has not been tested on a real ride yet.
```

## Setting up

1. Switch the node on and keep it close. If the node is paired with the Meshtastic phone app, disconnect it there first.
2. Open **Settings › LoRa** and switch on **LoRa group ride**. Allow “Nearby devices” (Bluetooth) when Android asks.
3. Under **Your node** tap **Search for node** and choose your node. Enter the PIN shown on the node when pairing.
4. Under **Group** one rider taps **Create group** and gives it a name. Northstar makes a new secret key and writes the group to the node as an additional channel; the other channels stay as they are.
5. The others tap **Scan QR code** and scan the code from **Show QR code** on the first tablet. **Paste link** does the same with a link. Riders with only the Meshtastic app can scan it there.
6. Tap **Search nearby**: every LoRa node in range is asked to answer with its position and name. Answers come within a minute; a node also appears by itself with its first packet.
7. Tap **Add to group** next to a rider, give a name and a color and tap **Save**. Members are stored on this tablet only (and in the settings backup).

```{figure} ../images/group-setup.webp
:alt: Group on the own node

The group on your node (simulated node)
```

```{figure} ../images/lora-users.webp
:alt: LoRa users nearby

LoRa users nearby with distance, age of the position and battery (simulated riders)
```

```{figure} ../images/lora-add.webp
:alt: Adding a node to the group

Adding a node to the group with a name and a color
```

The group stays on the nodes after switching off; nobody has to lead it. Anyone with the QR code can read the group. **Leave group** removes the channel from your node.

### Settings of the group ride

- **Show riders on the map:** hide them when you ride alone or need a clear map for a tricky passage.
- **Only group members:** nodes not saved as members are not shown on the map, and their messages don't pop up.
- **Send my position every:** 30 s, 1, 2 or 5 minutes; sooner after a move of 500 m. 868 MHz allows little airtime – 60 s suits a small group.
- **Edit / Remove from group / Forget node:** change a member, remove it, or forget your own node.

## Riding in a group

Riders appear on the map in their color with name, distance and the age of their last position. If a rider is not heard for a while, the last position stays and the marker fades. A meeting point is shown as an orange diamond.

```{figure} ../images/group-map.webp
:alt: Map with riders, a meeting point and a breakdown message

Map with riders, a meeting point and a breakdown message (simulated riders)
```

On the full-screen map the button bar has a **group button**. It opens the quick messages:

```{figure} ../images/group-messages.webp
:alt: The quick messages

The quick messages
```

- **OK / waiting here:** you wait at your position.
- **Break / fuel / photo:** a short stop.
- **Breakdown / help!:** shown in red to the others and stays on their map until they close it.
- **Meeting point here:** sets a meeting point for the group at your position.
- **Hide riders / Close:** hides the rider markers or closes the panel.
