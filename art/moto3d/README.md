# Moto Rush and Highway Dash 3D art

The Blender scripts that build the 3D models Moto Rush and Highway Dash's Highway Run draw with Filament. They write glTF binaries
(`.glb`) and textures into `app/src/main/assets/moto3d/`.

## What is ours and what is borrowed

| Model | Made from | Licence |
|---|---|---|
| The eight bike bodies (`bike_*.glb`), wheels, engines, lamps | Modelled here in `bikes.py` and `parts.py` | Ours |
| The rider (`RiderBody`, `RiderArms` in each bike) | Quaternius, *Animated Men* pack (`Smooth_Male_LongSleeve`), posed, dressed and given a helmet in `rider.py` | CC0 |
| Cars, taxi, SUV, van (`car_*.glb`) | Quaternius, *Cars* and *Public Transport* packs, resized and given our materials in `traffic.py` | CC0 |
| Lorry and bus | Modelled here in `traffic.py` | Ours |
| Highway Dash's player cars (`player_*.glb`) | Bodies from Quaternius' *Cars* pack (as for the traffic); cockpit, steering wheel, dials, mirror and rally kit modelled here in `player.py` | CC0 / ours |
| City Missions' dashboard (`cockpit_city.glb`) | Modelled here in `player.py` | Ours |
| Trees, bushes, rocks, palms | Quaternius, *Ultimate Stylized Nature* pack (meshes and smaller copies of its textures), in `scenery.py` | CC0 |
| Houses, cabin, towers, lamp, pole, cacti, tunnel mouth, bridge, gantry, far hills | Modelled here in `scenery.py` | Ours |
| Road and ground textures (`tex/`) | Generated in `scenery.py` | Ours |

Quaternius' packs are public domain (CC0 1.0): <https://quaternius.com>. No credit is required, but
it is given here with thanks.

## Rebuilding

You need Blender 4.2 or later as the `bpy` Python module (`pip install bpy`), plus `numpy` and
`pillow`. Put the downloaded packs under `art/moto3d/src/` (or point `MOTO3D_SRC` at them):

```
src/cars/        NormalCar1.blend NormalCar2.blend Taxi.blend SportsCar.blend SportsCar2.blend SUV.blend
src/transport/   Ambulance.blend Bus.blend ...
src/men/         Smooth_Male_LongSleeve.blend
src/nature/      AllModels.blend Textures/*.png
```

Then, from this folder:

```
python bikes.py              # all bikes with the rider
python traffic.py            # traffic
python player.py             # Highway Dash's coupe, muscle and rally cars (or name some)
python scenery.py            # textures, plants, buildings, props, hills, materials.glb
python scenery.py plants     # or just one group: tex plants buildings props hills donor
python preview.py ../../app/src/main/assets/moto3d/bike_sport.glb /tmp/sport.png front34
```

`preview.py` renders a model with Cycles from `side`, `front34`, `rear34`, `top` or `rider` (the
rider's own view, from the `Eye` node).

## Conventions the game relies on

- Blender's +Y is forward and +Z up; the exporter turns that into glTF's -Z forward and +Y up.
- Each bike has the nodes `Body`, `WheelF`, `WheelR` (origins on the axles), `RiderBody`,
  `RiderHead`, `RiderArms` and an empty `Eye`. Its paint is the material `Paint`, its second colour
  `Trim`, so the game can recolour every bike.
- Cars have `Paint` (recoloured per car), `CarHead`, `CarTail` (brightened when braking) and the
  objects `BlinkL` and `BlinkR` (shown while indicating).
- The player cars also have `Dash`, `Wheel` and the needles `NeedleSpeed` and `NeedleRev`, which
  the game turns about their own -Z in glTF, and an empty `Eye` for the cockpit camera. Their glass
  (`PlayerGlass`) is one-sided, so from inside you see out through it.
- `cockpit_city.glb` (`python player.py cockpit`) is City Missions' dashboard, built round the
  driver's eye at the origin: `Dash`, `Wheel`, `NeedleSpeed` and `NeedleRev`, turned like the player
  cars'. The town itself (streets, buildings, lights and markers) is built by the game.
- The tunnel mouth faces -Y, towards the rider coming in. The lamp's arm reaches towards -X.
- `materials.glb` holds one small quad per material (`Asphalt`, `Ground`, `Paint`, `Metal`, `Matte`,
  `Glow`); the game borrows these materials for the road it builds itself, and sets the textures in
  `tex/` on them.

## Checking the 3D view off the phone

`MotoRenderCheck` (in the app's unit tests) draws the ride in every scene and the garage, and
`RacerRenderCheck` Highway Run in every place, from both cameras, and `CityRenderCheck` City
Missions' town by day, dusk and night, into
pictures, using Filament built for a Linux computer and Mesa's software Vulkan driver (lavapipe).
Filament no longer ships desktop Java libraries, so `filament-desktop/CMakeLists.txt` builds its
Android JNI bridge against a desktop Filament of the same version as the app's (see
`gradle/libs.versions.toml`):

```
sudo apt install clang ninja-build cmake mesa-vulkan-drivers libvulkan-dev libc++-dev libc++abi-dev \
    libglu1-mesa-dev libxi-dev libxcomposite-dev libxxf86vm-dev libegl-dev
git clone --depth 1 --branch v1.75.1 https://github.com/google/filament.git
cd filament
cp -r <this folder>/filament-desktop jnidesk && echo 'add_subdirectory(jnidesk)' >> CMakeLists.txt
mkdir -p out/jniinc && ln -s "$PWD/out/libs/gltfio" out/jniinc/gltfio
CC=clang CXX=clang++ cmake -G Ninja -B out -DCMAKE_BUILD_TYPE=Release -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
    -DFILAMENT_SUPPORTS_VULKAN=ON -DFILAMENT_SKIP_SAMPLES=ON -DFILAMENT_SKIP_SDL2=ON
ninja -C out filament-jni gltfio-jni
```

Then, from the repository root:

```
./gradlew testDebugUnitTest --tests '*MotoRenderCheck*' -Pmoto3d.jni=<filament>/out/jnidesk -Pmoto3d.out=/tmp/moto3d
./gradlew testDebugUnitTest --tests '*RacerRenderCheck*' -Pmoto3d.jni=<filament>/out/jnidesk -Pmoto3d.out=/tmp/moto3d
./gradlew testDebugUnitTest --tests '*CityRenderCheck*' -Pmoto3d.jni=<filament>/out/jnidesk -Pmoto3d.out=/tmp/moto3d
```

`IconRenderCheck` draws the small pictures of every car and bike for the garages' lists on a
clear background (`-Pmoto3d.shots=icons`); `python3 art/moto3d/icons.py <out> app/src/main/res/drawable-nodpi`
crops them and saves them as `car3d_*.webp` and `bike3d_*.webp`.

The pictures are PPM files (`city_rider.ppm`, `garage_raptor.ppm` and so on). Pass
`-Pmoto3d.shots=countryside_chase,desert_rider` to draw only some, and `-Pmoto3d.metres=` to ride
further before drawing (Moto Rush only). Highway Run's pictures are `country_cockpit.ppm`,
`into_desert.ppm` (just before the desert begins), `crash_chase.ppm` and so on; City Missions'
are `day_chase.ppm`, `night_cockpit.ppm`, `park_chase.ppm`, `tour_chase.ppm`, `showcase.ppm`, `garage_gt.ppm` and so on.
