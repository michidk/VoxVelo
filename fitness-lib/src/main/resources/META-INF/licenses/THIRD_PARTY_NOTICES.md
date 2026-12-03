# Third-party notices

VoxVelo's own code is MIT licensed. See `LICENSE_voxvelo_fitness_lib` in the mod jar.

The Fitness Library may bundle VeloCore as `natives/<platform>/velocore.dll`, `libvelocore.so`
or `libvelocore.dylib`. VeloCore is a separate MIT licensed project. Its license is included in
`velocore-LICENSE.txt`; its dependencies and their full license texts are in `velocore-THIRD-PARTY.txt`.
These notices match the local VeloCore source revision documented in the README. Refresh them when
updating the external library. Builds without native libraries still include the notices.

VeloCore uses btleplug for Bluetooth and mdns-sd for OpenBikeControl network discovery. The Java jar
no longer bundles JmDNS. See VeloCore's notices for each native dependency's license.
