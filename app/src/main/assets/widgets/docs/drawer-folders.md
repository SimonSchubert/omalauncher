# Folder widgets in the app drawer

The drawer settings list folders supplied by installed widgets. Select a folder to show it
in the drawer, then save. Editing its membership in the original widget updates the drawer.
New folders made in drawer settings belong to the drawer.

Since owl 31, a widget can expose a public persisted state named `drawerFolder`:

```owl
state drawerFolder = {name: "Work", apps: []} persist
Text { text: drawerFolder.name }
```

Its apps are keys from android.drawer, including the a:, o:, l: or s: prefix.
Update this state in the widget's normal folder editor.
The launcher also supports existing folder widgets using an android.apps source and public
persisted title and picks states. Those picks are android.apps keys without the a: prefix.
Secret states are excluded.

The installed Play 1.18 release can export the same data through the drawer-tools.py helper.
An adapter in the widget publishes its own title and members when they change:

```owl
widget "my folder" {
  meta { owl: 9 }
state title = "Work" persist
state picks = [] persist
let drawerExport = toJson({name: title, apps: picks.map(k => "a:" + k)})
on drawerExport first {
  run("python ~/.config/omalauncher/drawer-tools.py publish my-folder.owl ${sh(drawerExport)}")
}
Text { text: title }
}
```

Declare Python in requires when adding that adapter. Each widget file must use its own file
name. Removing the widget removes its folder from the available list.
The launcher reads native state on owl 31 and uses exports on earlier releases.

Standard menu selection changes gestures.swipe-up to .stock-drawer.owl.
Custom menu selection changes it to drawer-custom.owl. Folder contents, category overrides and
layout preferences are kept in drawer-settings.json when switching.
