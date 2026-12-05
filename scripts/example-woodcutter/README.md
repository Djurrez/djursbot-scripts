# Example woodcutter

Template for new community scripts: chops the nearest tree of one type and stops when the inventory is full or the
chosen Woodcutting level is reached. After three clicks in a row without logs it logs out instead of trying forever.

- **Requirements:** an axe you can use, standing near the trees.
- **Options:** tree name, logs name, stop level.
- **Known limits:** does not bank or drop logs; it is an example, not a training script.

Copy this folder to start your own script: rename the folder, the package (`community.<name without dashes>`) and the
class, and fill in `script.properties`.
