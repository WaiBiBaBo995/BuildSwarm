package com.pureneko.buildswarm.server;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

public final class SwarmTests {
    @GameTest(structure="buildswarm:empty", maxTicks=400)
    public void compactStructures(GameTestHelper h) throws Exception { AssemblyGameTests.compactStructures(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=400)
    public void assemblyRoundTrip(GameTestHelper h) throws Exception { AssemblyGameTests.assemblyRoundTrip(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void blueprintExchange(GameTestHelper h) throws Exception { CrossVersionGameTests.blueprintExchange(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void librariesArePrivateAndPersistWithoutTheTool(GameTestHelper h) throws Exception { BlueprintLibraryGameTests.librariesArePrivateAndPersistWithoutTheTool(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void materialDataReadsLegacyAndPreservesComponents(GameTestHelper h) throws Exception { EditorGameTests.materialDataReadsLegacyAndPreservesComponents(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void hiddenPartsUseCopiedBlocksAndPreserveOriginal(GameTestHelper h) throws Exception { EditorGameTests.hiddenPartsUseCopiedBlocksAndPreserveOriginal(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=400)
    public void worldPackRoundTrip(GameTestHelper h) throws Exception { EditorGameTests.worldPackRoundTrip(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void externalDecorLoadsIntoVanillaEntities(GameTestHelper h) throws Exception { PersonalTemplateGameTests.externalDecorLoadsIntoVanillaEntities(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void externalSectionsKeepPairsAndSanitizeSignText(GameTestHelper h) throws Exception { PersonalTemplateGameTests.externalSectionsKeepPairsAndSanitizeSignText(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void bookmarksArePrivateAndDoNotReplaceTheProjection(GameTestHelper h) throws Exception { QuickSlotsGameTests.bookmarksArePrivateAndDoNotReplaceTheProjection(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void mixedPersonalTemplateKeepsBoundariesAndReprices(GameTestHelper h) throws Exception { PersonalTemplateGameTests.mixedPersonalTemplateKeepsBoundariesAndReprices(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void personalReferencesCheckShapeAndUseLocalPrices(GameTestHelper h) throws Exception { PersonalTemplateGameTests.personalReferencesCheckShapeAndUseLocalPrices(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void personalImportsRejectUntrustedFieldsAndGeometry(GameTestHelper h) throws Exception { PersonalTemplateGameTests.personalImportsRejectUntrustedFieldsAndGeometry(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void switchingFollowsOnlyTheEquippedTool(GameTestHelper h) throws Exception { RayModeGameTests.switchingFollowsOnlyTheEquippedTool(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void reviewPreservesSelectionUntilExplicitConfirmation(GameTestHelper h) throws Exception { SwarmGameTests.reviewPreservesSelectionUntilExplicitConfirmation(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void sameTickOverwriteChargesOnlyActualCapture(GameTestHelper h) throws Exception { SwarmGameTests.sameTickOverwriteChargesOnlyActualCapture(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void pickingFindsCompletedCatalogPartsAtAllFourAngles(GameTestHelper h) throws Exception { SwarmGameTests.pickingFindsCompletedCatalogPartsAtAllFourAngles(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void demolitionStrokeTogglesOnceUntilReleased(GameTestHelper h) throws Exception { SwarmGameTests.demolitionStrokeTogglesOnceUntilReleased(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void droneSlotClickUsesVanillaStackSizes(GameTestHelper h) throws Exception { SwarmGameTests.droneSlotClickUsesVanillaStackSizes(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void legacyDroneStorageAndIndependentSlots(GameTestHelper h) throws Exception { SwarmGameTests.legacyDroneStorageAndIndependentSlots(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void constructionPreviewFollowsPlacementOrder(GameTestHelper h) throws Exception { SwarmGameTests.constructionPreviewFollowsPlacementOrder(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void protectedGravityBlocksCannotCreateLooseDuplicates(GameTestHelper h) throws Exception { SwarmGameTests.protectedGravityBlocksCannotCreateLooseDuplicates(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void largePayloadReassemblesOutOfOrder(GameTestHelper h) throws Exception { SwarmGameTests.largePayloadReassemblesOutOfOrder(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void maximumBlueprintUsesCompressedItemData(GameTestHelper h) throws Exception { SwarmGameTests.maximumBlueprintUsesCompressedItemData(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void copySkipsClippedFixturesAndKeepsOtherBlocks(GameTestHelper h) throws Exception { SwarmGameTests.copySkipsClippedFixturesAndKeepsOtherBlocks(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void mixedCaptureRepricesClippedRecords(GameTestHelper h) throws Exception { SwarmGameTests.mixedCaptureRepricesClippedRecords(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=200)
    public void survivalBuildAndUndoConserveMaterialsAndDrones(GameTestHelper h) throws Exception { SwarmGameTests.survivalBuildAndUndoConserveMaterialsAndDrones(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void creativeFlightNeverBecomesAReservation(GameTestHelper h) throws Exception { SwarmGameTests.creativeFlightNeverBecomesAReservation(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void materialFlightsRespectEmptyRecipesAndRelativeAmounts(GameTestHelper h) throws Exception { SwarmGameTests.materialFlightsRespectEmptyRecipesAndRelativeAmounts(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void bundledStructureRecipeComesFromRecipeManager(GameTestHelper h) throws Exception { SwarmGameTests.bundledStructureRecipeComesFromRecipeManager(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void waterBasinHasManualCostAndContainedSources(GameTestHelper h) throws Exception { SwarmGameTests.waterBasinHasManualCostAndContainedSources(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=180)
    public void basinBuildCopyAndDismantle(GameTestHelper h) throws Exception { SwarmGameTests.basinBuildCopyAndDismantle(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void ordinaryCopyIgnoresWater(GameTestHelper h) throws Exception { SwarmGameTests.ordinaryCopyIgnoresWater(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void structureRecipeFlagsControlWhenMaterialsMayBeOmitted(GameTestHelper h) throws Exception { SwarmGameTests.structureRecipeFlagsControlWhenMaterialsMayBeOmitted(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void templateMaterialsCountPlacementItemsAndRejectPartialFixtures(GameTestHelper h) throws Exception { SwarmGameTests.templateMaterialsCountPlacementItemsAndRejectPartialFixtures(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void hiddenRecipeBlocksOldBlueprintButPreservesRefund(GameTestHelper h) throws Exception { SwarmGameTests.hiddenRecipeBlocksOldBlueprintButPreservesRefund(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void acceptedBuildKeepsSelectionOnlyWithContinuation(GameTestHelper h) throws Exception { SwarmGameTests.acceptedBuildKeepsSelectionOnlyWithContinuation(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void calibrationStationRequiresNamedPaperAndHasCategory(GameTestHelper h) throws Exception { SwarmGameTests.calibrationStationRequiresNamedPaperAndHasCategory(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void mixedInventoryPrioritizesMeAndRollsBackPartialCharge(GameTestHelper h) throws Exception { SwarmGameTests.mixedInventoryPrioritizesMeAndRollsBackPartialCharge(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void missingMaterialsAggregateAndKeepTranslationKeys(GameTestHelper h) throws Exception { SwarmGameTests.missingMaterialsAggregateAndKeepTranslationKeys(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void materialReservationIsAtomic(GameTestHelper h) throws Exception { SwarmGameTests.materialReservationIsAtomic(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void broadMaterialsDoNotStealSpecificComponents(GameTestHelper h) throws Exception { SwarmGameTests.broadMaterialsDoNotStealSpecificComponents(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void exactComponentsSurvivePaymentAndRefund(GameTestHelper h) throws Exception { SwarmGameTests.exactComponentsSurvivePaymentAndRefund(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void saveRestoresReservationsAndJobs(GameTestHelper h) throws Exception { SwarmGameTests.saveRestoresReservationsAndJobs(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void protectionBlocksDirectWritesBeforeDrops(GameTestHelper h) throws Exception { SwarmGameTests.protectionBlocksDirectWritesBeforeDrops(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void containerRequiresReleaseAndSecondHold(GameTestHelper h) throws Exception { SwarmGameTests.containerRequiresReleaseAndSecondHold(h); }
    @GameTest(structure="buildswarm:empty", maxTicks=100)
    public void batchUsesMeanLogarithmicDuration(GameTestHelper h) throws Exception { SwarmGameTests.batchUsesMeanLogarithmicDuration(h); }
}
