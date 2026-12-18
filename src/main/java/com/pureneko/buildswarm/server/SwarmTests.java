package com.pureneko.buildswarm.server;

import com.pureneko.buildswarm.BuildSwarm;
import java.util.HashMap;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.ResourceKey;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = BuildSwarm.ID)
public final class SwarmTests {
    @FunctionalInterface
    private interface Test {
        void run(GameTestHelper helper) throws Exception;
    }

    private record Case(String name, String batch, int timeout, Test test) {
        void run(GameTestHelper helper) {
            try {
                test.run(helper);
            } catch (RuntimeException ex) {
                throw ex;
            } catch (Exception ex) {
                throw new IllegalStateException(name, ex);
            }
        }
    }

    private static final List<Case> CASES = List.of(
        new Case("compactstructures", "assemblies", 400, AssemblyGameTests::compactStructures),
        new Case("assemblyroundtrip", "assemblies", 400, AssemblyGameTests::assemblyRoundTrip),
        new Case("blueprintexchange", "default", 100, CrossVersionGameTests::blueprintExchange),
        new Case("librariesareprivateandpersistwithoutthetool", "default", 100, BlueprintLibraryGameTests::librariesArePrivateAndPersistWithoutTheTool),
        new Case("materialdatareadslegacyandpreservescomponents", "default", 100, EditorGameTests::materialDataReadsLegacyAndPreservesComponents),
        new Case("hiddenpartsusecopiedblocksandpreserveoriginal", "default", 100, EditorGameTests::hiddenPartsUseCopiedBlocksAndPreserveOriginal),
        new Case("worldpackroundtrip", "editor_export", 400, EditorGameTests::worldPackRoundTrip),
        new Case("externaldecor", "default", 100, PersonalTemplateGameTests::externalDecorLoadsIntoVanillaEntities),
        new Case("externalsections", "default", 100, PersonalTemplateGameTests::externalSectionsKeepPairsAndSanitizeSignText),
        new Case("quickslots", "default", 100, QuickSlotsGameTests::bookmarksArePrivateAndDoNotReplaceTheProjection),
        new Case("mixedpersonaltemplatekeepsboundariesandreprices", "default", 100, PersonalTemplateGameTests::mixedPersonalTemplateKeepsBoundariesAndReprices),
        new Case("personalreferencescheckshapeanduselocalprices", "default", 100, PersonalTemplateGameTests::personalReferencesCheckShapeAndUseLocalPrices),
        new Case("personalimportsrejectuntrustedfieldsandgeometry", "default", 100, PersonalTemplateGameTests::personalImportsRejectUntrustedFieldsAndGeometry),
        new Case("switchingfollowsonlytheequippedtool", "default", 100, RayModeGameTests::switchingFollowsOnlyTheEquippedTool),
        new Case("reviewpreservesselectionuntilexplicitconfirmation", "default", 100, SwarmGameTests::reviewPreservesSelectionUntilExplicitConfirmation),
        new Case("sametickoverwritechargesonlyactualcapture", "default", 100, SwarmGameTests::sameTickOverwriteChargesOnlyActualCapture),
        new Case("pickingfindscompletedcatalogpartsatallfourangles", "default", 100, SwarmGameTests::pickingFindsCompletedCatalogPartsAtAllFourAngles),
        new Case("demolitionstroketogglesonceuntilreleased", "default", 100, SwarmGameTests::demolitionStrokeTogglesOnceUntilReleased),
        new Case("droneslotclickusesvanillastacksizes", "default", 100, SwarmGameTests::droneSlotClickUsesVanillaStackSizes),
        new Case("legacydronestorageandindependentslots", "default", 100, SwarmGameTests::legacyDroneStorageAndIndependentSlots),
        new Case("constructionpreviewfollowsplacementorder", "default", 100, SwarmGameTests::constructionPreviewFollowsPlacementOrder),
        new Case("protectedgravityblockscannotcreatelooseduplicates", "default", 100, SwarmGameTests::protectedGravityBlocksCannotCreateLooseDuplicates),
        new Case("largepayloadreassemblesoutoforder", "default", 100, SwarmGameTests::largePayloadReassemblesOutOfOrder),
        new Case("maximumblueprintusescompresseditemdata", "default", 100, SwarmGameTests::maximumBlueprintUsesCompressedItemData),
        new Case("copyskipsclippedfixturesandkeepsotherblocks", "default", 100, SwarmGameTests::copySkipsClippedFixturesAndKeepsOtherBlocks),
        new Case("mixedcapturerepricesclippedrecords", "default", 100, SwarmGameTests::mixedCaptureRepricesClippedRecords),
        new Case("survivalbuildandundoconservematerialsanddrones", "default", 200, SwarmGameTests::survivalBuildAndUndoConserveMaterialsAndDrones),
        new Case("creativeflightneverbecomesareservation", "creative_flight", 100, SwarmGameTests::creativeFlightNeverBecomesAReservation),
        new Case("materialflightsrespectemptyrecipesandrelativeamounts", "default", 100, SwarmGameTests::materialFlightsRespectEmptyRecipesAndRelativeAmounts),
        new Case("bundledstructurerecipecomesfromrecipemanager", "default", 100, SwarmGameTests::bundledStructureRecipeComesFromRecipeManager),
        new Case("waterbasinhasmanualcostandcontainedsources", "default", 100, SwarmGameTests::waterBasinHasManualCostAndContainedSources),
        new Case("basinbuildcopyanddismantle", "basin_build", 180, SwarmGameTests::basinBuildCopyAndDismantle),
        new Case("ordinarycopyignoreswater", "default", 100, SwarmGameTests::ordinaryCopyIgnoresWater),
        new Case("structurerecipeflagscontrolwhenmaterialsmaybeomitted", "default", 100, SwarmGameTests::structureRecipeFlagsControlWhenMaterialsMayBeOmitted),
        new Case("templatematerialscountplacementitemsandrejectpartialfixtures", "default", 100, SwarmGameTests::templateMaterialsCountPlacementItemsAndRejectPartialFixtures),
        new Case("hiddenrecipeblocksoldblueprintbutpreservesrefund", "default", 100, SwarmGameTests::hiddenRecipeBlocksOldBlueprintButPreservesRefund),
        new Case("acceptedbuildkeepsselectiononlywithcontinuation", "default", 100, SwarmGameTests::acceptedBuildKeepsSelectionOnlyWithContinuation),
        new Case("ae2wirelesspaymentandpatterntransfer", "default", 100, SwarmGameTests::ae2WirelessPaymentAndPatternTransfer),
        new Case("calibrationstationrequiresnamedpaperandhascategory", "default", 100, SwarmGameTests::calibrationStationRequiresNamedPaperAndHasCategory),
        new Case("mixedinventoryprioritizesmeandrollsbackpartialcharge", "default", 100, SwarmGameTests::mixedInventoryPrioritizesMeAndRollsBackPartialCharge),
        new Case("missingmaterialsaggregateandkeeptranslationkeys", "default", 100, SwarmGameTests::missingMaterialsAggregateAndKeepTranslationKeys),
        new Case("materialreservationisatomic", "default", 100, SwarmGameTests::materialReservationIsAtomic),
        new Case("broadmaterialsdonotstealspecificcomponents", "default", 100, SwarmGameTests::broadMaterialsDoNotStealSpecificComponents),
        new Case("exactcomponentssurvivepaymentandrefund", "default", 100, SwarmGameTests::exactComponentsSurvivePaymentAndRefund),
        new Case("saverestoresreservationsandjobs", "default", 100, SwarmGameTests::saveRestoresReservationsAndJobs),
        new Case("protectionblocksdirectwritesbeforedrops", "default", 100, SwarmGameTests::protectionBlocksDirectWritesBeforeDrops),
        new Case("containerrequiresreleaseandsecondhold", "default", 100, SwarmGameTests::containerRequiresReleaseAndSecondHold),
        new Case("batchusesmeanlogarithmicduration", "default", 100, SwarmGameTests::batchUsesMeanLogarithmicDuration)
    );

    @SubscribeEvent
    public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            for (var test : CASES) registry.register(BuildSwarm.id(test.name()), test::run);
        });
    }

    @SubscribeEvent
    public static void instances(RegisterGameTestsEvent event) {
        var environments = new HashMap<String, Holder<TestEnvironmentDefinition<?>>>();
        for (var test : CASES) {
            var id = BuildSwarm.id(test.name());
            var env = environments.computeIfAbsent(test.batch(), key -> event.registerEnvironment(BuildSwarm.id(key)));
            var data = new TestData<>(env, BuildSwarm.id("empty"), test.timeout(), 0, true);
            event.registerTest(id, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id), data));
        }
    }
}
