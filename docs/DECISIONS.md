Kevin Chen

Added extra feature: (one sentence)
The ability to push rocks and ramps around to progress further in the game. 
This is the right size, because it implies that I need some type of dynamic collision detection and collision resolution (I am aiming for grid based). I expect it to change play because I want to design levels that require the player to push ramps around in order to progress higher in the map, to push boulders in holes or to use goat charges to break blocks as a method of reaching new areas. The tests would check collision edge cases of when a player is in contact with a pushable object, they would check when a player can/cannot push blocks, they would check that pushed blocks are correctly updated in the game map, and that goats break only blocks that are breakable. 

Decomposition:
1. Isometric rendering of grid tiles and player with substitute sprites
- Oracle: eyes
2. Order objects based on back to front, bottom to top rendering order
- Oracle: eyes
2. Keyboard input for player movement
- Oracle: run
3. Animation and sprite retrieval infrastructure for tiles
Oracle: test + run
4. Collision detection between player and inanimate objects
Oracle: test + run
5. Implement goal tiles and level transitions
Oracle: run + test
6. Title screen, status bar
Oracle: eyes + run
7. Restarting + level skipping
Oracle: eyes + run
8. Twist 1: breakable objects
Oracle: test + run
9. Add in goat enemy
Oracle: test + run
10. Twist 2: Pushable objects
Oracle: test + run
11. Add in vines enemy
Oracle: test + run
12. Add coins
Oracle: test + run
12. Level design
Oracle: eyes + run

<!-- Tour:
1. Two kinds of opponents: 
- Goats: You will first see goats on the second level
- Vines: You will first see vines on the third level
2. Three things in the world: 
- Elevated ground tiles act as walls that the player cannot climb
- Coins add to your score and are incentives to explore new areas
- Ramps act as methods to climb to a new grid height to progress the level
3. Three stages: There are 5 levels, and you can press n to go backwards a level and m to go forwards
4. Animation: player has idle and walk animations, and both the goat and vine enemies have animations when they move around
5. Twists: breakable and pushable objects

Prompt entries (6-8 total for most important prompts): -->
