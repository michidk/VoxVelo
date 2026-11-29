# Third-party notices

VoxVelo's own code is MIT licensed. See `LICENSE_voxvelo_fitness_lib` in the mod jar.

The Fitness Library may bundle TrainerLink as `natives/<platform>/trainerlink.dll`, `libtrainerlink.so`
or `libtrainerlink.dylib`. TrainerLink is a separate MIT licensed project. Its license is included in
`trainerlink-LICENSE.txt`; its dependencies and their full license texts are in `trainerlink-THIRD-PARTY.txt`.
These notices match the local TrainerLink source revision documented in the README. Refresh them when
updating the external library. Builds without native libraries still include the notices.

TrainerLink uses btleplug for Bluetooth and mdns-sd for OpenBikeControl network discovery. The Java jar
no longer bundles JmDNS. See TrainerLink's notices for each native dependency's license.
